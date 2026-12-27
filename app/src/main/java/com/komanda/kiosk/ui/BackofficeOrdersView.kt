package com.komanda.kiosk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.komanda.kiosk.core.network.HistoryOrder
import com.komanda.kiosk.core.network.OrderDto
import com.komanda.kiosk.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val filters = linkedMapOf(
    null to "Todos", "approved" to "Recibidos", "preparing" to "En preparación",
    "ready" to "Listos", "delivered" to "Entregados", "cancelled" to "Cancelados"
)

private fun fulfillmentLabel(status: String?) = when (status) {
    "approved" -> "Recibido"
    "preparing" -> "En preparación"
    "ready" -> "Listo"
    "delivered" -> "Entregado"
    "cancelled" -> "Cancelado"
    else -> "Sin estado"
}

private fun paymentLabel(status: String) = when (status) {
    "paid" -> "Cobrado"
    "pending" -> "Pago pendiente"
    "refunded" -> "Pago devuelto"
    "verification_required" -> "Pago en revisión"
    "failed" -> "Pago rechazado"
    else -> "Sin confirmar"
}

private val argentina = Locale.forLanguageTag("es-AR")
private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yy · HH:mm", argentina)

private fun orderDate(value: String) = runCatching {
    Instant.parse(value).atZone(ZoneId.systemDefault()).format(dateFormat)
}.getOrDefault("Fecha no disponible")

internal fun orderAmount(value: String, currency: String): String {
    val amount = value.toBigDecimalOrNull() ?: return "$currency $value"
    val format = NumberFormat.getNumberInstance(argentina).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return (if (currency == "ARS") "$ " else "$currency ") + format.format(amount)
}

@Composable
internal fun BackofficeOrdersView(orders: BackofficeOrders) {
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<HistoryOrder?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(100) },
                modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(16.dp),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                label = { Text("Nº de pedido o cliente", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = if (query.isBlank()) null else ({
                    IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") }
                })
            )
            IconButton(onClick = { refresh++ }) { Icon(Icons.Default.Refresh, "Actualizar historial") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEach { (value, label) ->
                FilterChip(
                    selected = status == value, onClick = { status = value }, label = { Text(label) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Zinc100, selectedLabelColor = Zinc950)
                )
            }
        }
        notice?.let { message ->
            Row(
                Modifier.fillMaxWidth().background(Zinc800, RoundedCornerShape(12.dp)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(message, Modifier.weight(1f).padding(vertical = 10.dp), fontSize = 14.sp)
                IconButton(onClick = { notice = null }) { Icon(Icons.Default.Close, "Cerrar aviso") }
            }
        }
        key(orders, query, status, refresh) {
            OrderGrid(
                orders, query, status, onSelect = { selected = it; notice = null },
                onClear = { query = ""; status = null }
            )
        }
    }

    selected?.let { row ->
        OrderDialog(orders, row, onDismiss = { selected = null }) { result ->
            selected = null
            refresh++
            val message = when (result) {
                RefundResult.RECORDED -> "Devolución registrada. El pedido quedó cancelado."
                RefundResult.ALREADY_REFUNDED -> "La devolución ya estaba registrada. No vuelvas a entregar efectivo."
                RefundResult.CHANGED -> "El pedido cambió. Revisá el detalle actualizado."
                RefundResult.DENIED -> "No tenés permiso para devolver este pedido. Verificá tu sesión."
                RefundResult.UNCONFIRMED -> "No se pudo confirmar la devolución. Revisá el historial antes de entregar efectivo."
            }
            notice = "#${row.purchaseNumber} · $message"
        }
    }
}

@Composable
private fun OrderGrid(
    orders: BackofficeOrders, query: String, status: String?,
    onSelect: (HistoryOrder) -> Unit, onClear: () -> Unit
) {
    var rows by remember { mutableStateOf(emptyList<HistoryOrder>()) }
    var cursor by remember { mutableStateOf<String?>(null) }
    var next by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(cursor, retry) {
        loading = true
        failed = false
        try {
            if (cursor == null && query.isNotBlank()) delay(300)
            val page = orders.history(query, status, cursor)
            rows = (rows + page.data).distinctBy { it.id }
            next = page.nextCursor?.takeIf { it.isNotBlank() && it != cursor }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(rows, key = { it.id }) { row ->
            Card(
                onClick = { onSelect(row) }, shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Zinc900), border = BorderStroke(1.dp, KomandaTokens.Border)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#${row.purchaseNumber}", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        StatusBadge(row.fulfillmentStatus)
                    }
                    Text(row.customerName.ifBlank { "Mostrador" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${orderAmount(row.total, row.currency)} · ${paymentLabel(row.paymentStatus)}", color = Zinc300)
                    HorizontalDivider(color = KomandaTokens.Border)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(orderDate(row.updatedAt), Modifier.weight(1f), fontSize = 13.sp, color = Zinc400)
                        Text("Ver detalle", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(28.dp))
                    failed -> {
                        Text("No se pudo cargar el historial.", color = Red400)
                        OutlinedButton(onClick = { retry++ }) { Text("Reintentar") }
                    }
                    rows.isEmpty() -> {
                        Text("No hay pedidos para mostrar.", color = Zinc400)
                        if (query.isNotEmpty() || status != null) {
                            TextButton(onClick = onClear) { Text("Limpiar filtros") }
                        }
                    }
                    next != null -> OutlinedButton(onClick = { cursor = next }) { Text("Ver más pedidos") }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String) {
    val color = when (status) {
        "ready" -> Emerald600
        "cancelled" -> Red400
        "delivered" -> Zinc300
        else -> Amber400
    }
    Text(
        fulfillmentLabel(status), color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(color.copy(alpha = 0.12f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

@Composable
private fun OrderDialog(
    orders: BackofficeOrders, row: HistoryOrder, onDismiss: () -> Unit, onResult: (RefundResult) -> Unit
) {
    var retry by remember { mutableIntStateOf(0) }
    var order by remember { mutableStateOf<OrderDto?>(null) }
    var failed by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val close = {
        if (!sending) {
            if (confirming) confirming = false else onDismiss()
        }
    }
    LaunchedEffect(row.id, retry) {
        failed = false
        try {
            order = orders.detail(row.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(dismissOnBackPress = !sending, dismissOnClickOutside = !sending)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().imePadding(),
            shape = RoundedCornerShape(24.dp), color = Zinc900, border = BorderStroke(1.dp, KomandaTokens.Border)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Pedido #${row.purchaseNumber}", Modifier.weight(1f), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    IconButton(onClick = close, enabled = !sending) { Icon(Icons.Default.Close, "Cerrar") }
                }
                val detail = order
                if (detail == null) {
                    if (failed) {
                        Text("No se pudo consultar el pedido.", color = Red400)
                        OutlinedButton(onClick = { retry++ }) { Text("Reintentar") }
                    } else CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    return@Column
                }
                val restriction = detail.refundRestriction()
                key(confirming) {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(row.customerName.ifBlank { "Mostrador" }, fontWeight = FontWeight.Medium)
                        if (confirming) {
                            Text("¿Cancelar el pedido y devolver el efectivo?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            AmountText(orderAmount(detail.total, detail.currency), 25.sp, Red400, FontWeight.Bold)
                            Text("Se registrará un egreso por el total de la venta. Esta acción no se puede deshacer.", color = Zinc400)
                            OutlinedTextField(
                                value = reason, onValueChange = { reason = it.take(200) },
                                modifier = Modifier.fillMaxWidth(), enabled = !sending, minLines = 2, maxLines = 3,
                                label = { Text("Motivo de la devolución") }, shape = RoundedCornerShape(14.dp)
                            )
                            listOf("Venta duplicada", "El cliente canceló").forEach { suggestion ->
                                OutlinedButton(onClick = { reason = suggestion }, enabled = !sending) { Text(suggestion) }
                            }
                        } else {
                            OrderDetail(row, detail)
                            if (restriction != null) Text(restriction, color = Zinc400)
                        }
                    }
                }
                if (restriction == null) {
                    Button(
                        onClick = {
                            if (!confirming) confirming = true
                            else if (!sending && reason.isNotBlank()) {
                                sending = true
                                scope.launch { onResult(orders.refund(detail, reason.trim())) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Red400, contentColor = Zinc950),
                        enabled = !sending && (!confirming || reason.isNotBlank())
                    ) {
                        Text(when {
                            sending -> "Registrando…"
                            confirming -> "Confirmar devolución"
                            else -> "Devolver efectivo"
                        }, fontWeight = FontWeight.Bold)
                    }
                }
                if (confirming) TextButton(onClick = close, enabled = !sending, modifier = Modifier.fillMaxWidth()) {
                    Text("Volver al detalle")
                }
            }
        }
    }
}

@Composable
private fun OrderDetail(row: HistoryOrder, order: OrderDto) {
    val tender = when (order.tender) {
        "cash" -> "Efectivo"
        "mercadopago" -> "Mercado Pago"
        "posnet" -> "Posnet"
        else -> "Medio sin informar"
    }
    StatusBadge(order.fulfillmentStatus)
    Text("$tender · ${paymentLabel(order.paymentStatus)}", color = Zinc300)
    order.createdAt?.let { Text(orderDate(it), color = Zinc400, fontSize = 14.sp) }
    HorizontalDivider(color = KomandaTokens.Border)
    order.lines.forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${line.quantity} × ${line.name}", Modifier.weight(1f))
            Text(orderAmount(line.lineTotal, order.currency))
        }
    }
    if (order.discountTotal.toBigDecimalOrNull()?.signum() == 1) {
        Text("Descuento  −${orderAmount(order.discountTotal, order.currency)}", color = Zinc300)
    }
    AmountText("Total  ${orderAmount(order.total, order.currency)}", 21.sp, Zinc100, FontWeight.Bold)
    if (row.version != order.version) {
        Text("El pedido cambió desde la última consulta. Actualizá el historial para ver los cambios.", color = Amber400)
    } else if (row.changes.isNotEmpty()) {
        HorizontalDivider(color = KomandaTokens.Border)
        Text("Cambios de estado", fontWeight = FontWeight.SemiBold)
        row.changes.asReversed().forEach { change ->
            val from = change.fromStatus?.let { fulfillmentLabel(it) + " → " }.orEmpty()
            Text(from + fulfillmentLabel(change.toStatus) + " · " + orderDate(change.occurredAt), fontSize = 14.sp, color = Zinc400)
            change.reason?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 14.sp) }
        }
    }
}
