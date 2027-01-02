package com.komanda.kiosk.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.komanda.kiosk.core.network.TopProductDto
import com.komanda.kiosk.ui.theme.*
import java.text.Normalizer

private val accents = Regex("\\p{M}+")

private fun String.searchKey() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(accents, "").lowercase()

internal fun List<TopProductDto>.matchingSales(query: String): List<TopProductDto> {
    val term = query.trim().searchKey()
    if (term.isEmpty()) return this
    return filter { term in it.productName.searchKey() || term in it.categoryName.orEmpty().searchKey() }
}

internal fun List<TopProductDto>.bySalesAmount() =
    sortedByDescending { it.totalRevenue.toBigDecimalOrNull() }

private fun List<TopProductDto>.summary(): String {
    val units = sumOf { it.totalQuantity.toLong() }
    val products = if (size == 1) "1 producto" else "$size productos"
    return "$products · " + if (units == 1L) "1 unidad" else "$units unidades"
}

@Composable
internal fun ProductSalesSummary(sales: List<TopProductDto>, preset: AnalyticsRangePreset) {
    var showAll by remember(preset) { mutableStateOf(false) }
    val summary = remember(sales) { if (sales.isEmpty()) "Sin ventas en el período" else sales.summary() }
    Surface(
        onClick = { showAll = true }, enabled = sales.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(), color = Zinc950,
        shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, KomandaTokens.Border)
    ) {
        Row(
            Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Default.Inventory2, null, tint = Emerald600)
            Column(Modifier.weight(1f)) {
                Text("Productos vendidos", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Zinc100)
                Text(summary, fontSize = 13.sp, color = Zinc400)
            }
            if (sales.isNotEmpty()) {
                Text("Ver todos", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Zinc100)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Zinc300)
            }
        }
    }
    if (showAll && sales.isNotEmpty()) {
        ProductSalesDialog(sales, preset) { showAll = false }
    }
}

@Composable
private fun ProductSalesDialog(sales: List<TopProductDto>, preset: AnalyticsRangePreset, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var byAmount by remember { mutableStateOf(false) }
    val sorted = remember(sales, byAmount) { if (byAmount) sales.bySalesAmount() else sales }
    val results = remember(sorted, query) { sorted.matchingSales(query) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.imePadding().padding(12.dp).widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp), color = Zinc900, border = BorderStroke(1.dp, KomandaTokens.Border)
        ) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Productos vendidos", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("${preset.label} · ${results.summary()}", fontSize = 13.sp, color = Zinc400)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Cerrar productos vendidos") }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    label = { Text("Buscar producto o categoría") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else ({
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Borrar búsqueda") }
                    })
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Producto", Modifier.weight(0.44f), fontSize = 13.sp, color = Zinc400)
                    SortHeader("Unidades", !byAmount, Modifier.weight(0.25f)) { byAmount = false }
                    SortHeader("Importe", byAmount, Modifier.weight(0.31f)) { byAmount = true }
                }
                HorizontalDivider(color = KomandaTokens.Border)
                if (results.isEmpty()) {
                    Text("No hay coincidencias.", Modifier.padding(vertical = 24.dp), color = Zinc400)
                    TextButton(onClick = { query = "" }) { Text("Limpiar búsqueda") }
                } else key(query, byAmount) {
                    LazyColumn {
                        items(results) { product ->
                            ProductSalesRow(product)
                            HorizontalDivider(color = KomandaTokens.BorderSubtle)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SortHeader(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, color = if (selected) Zinc100 else Zinc400)
            if (selected) Icon(Icons.Default.ArrowDownward, "De mayor a menor", Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ProductSalesRow(product: TopProductDto) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(0.44f).padding(end = 10.dp)) {
            Text(product.productName, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Zinc100)
            val detail = listOfNotNull(
                "Combo".takeIf { product.sourceComboId != null },
                product.categoryName?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, fontSize = 13.sp, color = Zinc400)
        }
        Box(Modifier.weight(0.25f), contentAlignment = Alignment.CenterEnd) {
            Text(product.totalQuantity.toString(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.weight(0.31f).padding(start = 10.dp), contentAlignment = Alignment.CenterEnd) {
            AmountText(orderAmount(product.totalRevenue, "ARS"), 15.sp, Emerald600, FontWeight.SemiBold)
        }
    }
}
