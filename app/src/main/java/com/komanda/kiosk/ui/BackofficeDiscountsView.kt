package com.komanda.kiosk.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.komanda.kiosk.core.network.DiscountPage
import com.komanda.kiosk.core.network.NewDiscount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun BackofficeDiscountsView(manager: EspressoManager) {
    val jobs = rememberCoroutineScope()
    var offset by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<DiscountPage?>(null) }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    fun save(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        jobs.launch {
            try {
                action()
                message = "Descuento guardado."
                refresh++
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "No se pudo guardar." }
            finally { busy = false }
        }
    }
    LaunchedEffect(offset, refresh) {
        manager.loadCatalog()
        page = null
        try { page = manager.listDiscounts(offset) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { message = e.message ?: "No se pudo cargar la lista." }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Descuentos por código de barras", style = MaterialTheme.typography.headlineSmall)
        if (message.isNotEmpty()) Text(message)
        if (creating) {
            NewDiscountForm(manager, busy, onCancel = { creating = false }) { input ->
                save { manager.createDiscount(input); creating = false; offset = 0 }
            }
        } else {
            Button(onClick = { creating = true; message = "" }, enabled = !busy) { Text("Nuevo descuento") }
            Text("También podés asociar un EPC a un cupón existente. Dejá el campo vacío para quitarlo.")
            TextButton(onClick = { refresh++ }, enabled = !busy) { Text("Actualizar lista") }
            page?.items?.forEach { coupon -> key(coupon.id, coupon.version) {
                var epc by remember { mutableStateOf(coupon.epc.orEmpty()) }
                HorizontalDivider()
                Text("${coupon.code} · ${coupon.name}")
                DiscountField("Código de barras / EPC", epc) { epc = it }
                TextButton(enabled = !busy && epc.trim() != coupon.epc.orEmpty(),
                    onClick = { save { manager.setDiscountEpc(coupon, epc) } }) { Text("Guardar EPC") }
            } }
            if (page?.total == 0) Text("Todavía no hay descuentos.")
            Row {
                if (offset > 0) TextButton(enabled = !busy, onClick = { offset = (offset - 50).coerceAtLeast(0) }) { Text("Anterior") }
                page?.let { if (offset + it.items.size < it.total) TextButton(enabled = !busy, onClick = { offset += it.items.size }) { Text("Siguiente") } }
            }
        }
    }
}

@Composable
private fun DiscountField(label: String, value: String, change: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun NewDiscountForm(manager: EspressoManager, busy: Boolean, onCancel: () -> Unit, onSave: (NewDiscount) -> Unit) {
    var code by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
    var epc by remember { mutableStateOf("") }; var description by remember { mutableStateOf("") }
    var percent by remember { mutableStateOf(true) }; var value by remember { mutableStateOf("") }
    var minimum by remember { mutableStateOf("") }; var limit by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }; var end by remember { mutableStateOf("") }
    var cash by remember { mutableStateOf(false) }; var active by remember { mutableStateOf(true) }
    var scope by remember { mutableStateOf("global") }; val targets = remember { mutableStateListOf<String>() }
    val categories by manager.categories.collectAsStateWithLifecycle()
    val items by manager.backofficeItems.collectAsStateWithLifecycle()
    DiscountField("Código promocional", code) { code = it }
    DiscountField("Nombre", name) { name = it }
    DiscountField("Código de barras / EPC", epc) { epc = it }
    DiscountField("Descripción (opcional)", description) { description = it }
    DiscountToggle("Porcentaje (desactivar para monto fijo)", percent) { percent = it }
    DiscountField(if (percent) "Porcentaje" else "Monto fijo", value) { value = it }
    DiscountField("Compra mínima (opcional)", minimum) { minimum = it }
    DiscountField("Máximo de canjes (opcional)", limit) { limit = it }
    DiscountField("Desde (opcional, ISO 8601 con zona horaria)", start) { start = it }
    DiscountField("Hasta (opcional, ISO 8601 con zona horaria)", end) { end = it }
    DiscountToggle("Solo efectivo", cash) { cash = it }
    DiscountToggle("Activo", active) { active = it }
    Text("Alcance")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("global" to "Todo", "category" to "Categorías", "item" to "Productos").forEach { (id, label) ->
            FilterChip(selected = scope == id, onClick = { if (scope != id) { scope = id; targets.clear() } }, label = { Text(label) })
        }
    }
    val choices = when (scope) {
        "category" -> categories.map { it.id to it.name }
        "item" -> items.map { it.id to it.name }
        else -> emptyList()
    }
    choices.forEach { (id, label) -> DiscountToggle(label, id in targets) { if (it) targets.add(id) else targets.remove(id) } }
    Row {
        Button(enabled = !busy && code.isNotBlank() && name.isNotBlank() && value.isNotBlank() && epc.isNotBlank() &&
            (limit.isBlank() || (limit.toIntOrNull() ?: 0) > 0) && (scope == "global" || targets.isNotEmpty()), onClick = {
            onSave(NewDiscount(code.trim(), name.trim(), epc.trim(), description.ifBlank { null },
                if (percent) "percentage" else "fixed_amount", value.trim().replace(',', '.'), minimum.trim().replace(',', '.').ifBlank { "0" },
                limit.toIntOrNull(), start.trim().ifBlank { null }, end.trim().ifBlank { null }, scope, if (cash) "cash" else "all", active,
                if (scope == "category") targets.toList() else emptyList(), if (scope == "item") targets.toList() else emptyList()))
        }) { Text("Crear descuento") }
        TextButton(enabled = !busy, onClick = onCancel) { Text("Cancelar") }
    }
}

@Composable
private fun DiscountToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked, change); Text(label) }
}
