package com.komanda.kiosk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.komanda.kiosk.core.network.CatalogItemDto
import com.komanda.kiosk.ui.theme.Emerald600
import com.komanda.kiosk.ui.theme.KomandaTokens
import com.komanda.kiosk.ui.theme.Zinc300
import com.komanda.kiosk.ui.theme.Zinc400
import com.komanda.kiosk.ui.theme.Zinc700
import com.komanda.kiosk.ui.theme.Zinc800
import com.komanda.kiosk.ui.theme.Zinc900
import com.komanda.kiosk.ui.theme.Zinc950
import java.util.UUID
import kotlinx.coroutines.launch

internal data class EditableProductRow(
    val localId: String = UUID.randomUUID().toString(),
    val name: String = "",
    val price: String = "",
    val itemType: String = "unit",
    val barcode: String = "",
    val trackStock: Boolean = false,
    val stockQuantity: String = ""
) {
    fun withBarcode(code: String): EditableProductRow {
        val label = ScaleBarcodeParser.parse(code) ?: return copy(barcode = code)
        return copy(itemType = "weighted", barcode = label.pluCode, trackStock = false)
    }

    // A keyboard scanner may still send a 15th digit. Normalize the PLU when saving.
    fun withBarcodeInput(code: String): EditableProductRow =
        if (ScaleBarcodeParser.parse(code) == null) copy(barcode = code)
        else copy(itemType = "weighted", barcode = code, trackStock = false)
}

internal fun productsForEditor(
    items: List<CatalogItemDto>,
    categoryId: String?,
    search: String
): List<CatalogItemDto> {
    val query = search.trim()
    if (query.isEmpty()) return items.filter { categoryId != null && it.categoryId == categoryId }
    val plu = ScaleBarcodeParser.parse(query)?.pluCode
    return items.filter {
        it.name.contains(query, ignoreCase = true) ||
            it.barcode?.contains(query, ignoreCase = true) == true ||
            (plu != null && it.barcode == plu)
    }
}

@Composable
fun BackofficeProductsView(
    espressoManager: EspressoManager,
    isOwner: Boolean
) {
    val categories by espressoManager.categories.collectAsStateWithLifecycle()
    val items by espressoManager.backofficeItems.collectAsStateWithLifecycle()
    val isLoading by espressoManager.isLoading.collectAsStateWithLifecycle()
    val statusMessage by espressoManager.statusMessage.collectAsStateWithLifecycle()

    val draftCategories = categories.filter { it.status == "draft" }
    val draftItems = items.filter { it.status == "draft" }
    val scope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf(EditableProductRow()) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var refreshFailed by remember { mutableStateOf(false) }
    var showNewCategory by remember { mutableStateOf(false) }
    var editingItemId by remember { mutableStateOf<String?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    var scanningRowId by remember { mutableStateOf<String?>(null) }

    val selectedCategory = categories.find { it.id == selectedCategoryId }

    if (!isOwner) {
        OwnerOnlyNotice(
            title = "Carga de productos restringida",
            description = "La carga manual y en bulk de productos requiere autorización del Propietario del comercio."
        )
        return
    }

    // Other terminals can change the catalog while this kiosk is taking orders.
    suspend fun refreshProducts() {
        refreshFailed = !espressoManager.loadCatalog()
    }
    LaunchedEffect(espressoManager) { refreshProducts() }
    val visibleItems = remember(items, selectedCategoryId, search) {
        productsForEditor(items, selectedCategoryId, search)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Header
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.25.dp, KomandaTokens.PrismRingBrush, RoundedCornerShape(24.dp)),
            colors = CardDefaults.cardColors(containerColor = Zinc900),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = KomandaTokens.AccentTertiary.copy(alpha = 0.15f), modifier = Modifier.size(44.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = KomandaTokens.AccentTertiary, modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = "Productos",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = KomandaTokens.TextPrimary
                        )
                        Text(
                             text = "Explorá y editá el catálogo por categoría. Las altas se guardan como borrador.",
                            fontSize = 13.sp,
                            color = Zinc400
                        )
                    }
                }
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = KomandaTokens.AccentTertiary.copy(alpha = 0.12f),
                border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.AccentTertiary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = statusMessage ?: "",
                    color = KomandaTokens.AccentTertiary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Zinc900),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Catálogo", color = KomandaTokens.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { scope.launch { refreshProducts() } }, enabled = !isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Actualizar")
                    }
                }
                if (refreshFailed) {
                    Text("No se pudo actualizar el catálogo. Los datos pueden estar desactualizados.", color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    label = { Text("Buscar por nombre, código o PLU en todas las categorías") },
                    singleLine = true, colors = darkFieldColors(), modifier = Modifier.fillMaxWidth()
                )
                CategoryDropdown(
                    categories = categories.map {
                        it.id to if (it.status == "active") it.name else "${it.name} · ${catalogStatusLabel(it.status)}"
                    },
                    selectedId = selectedCategoryId,
                    onSelect = { selectedCategoryId = it; search = ""; formError = null },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { showNewCategory = true }, enabled = !isLoading) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Nueva categoría")
                }
                if (selectedCategory == null && search.isBlank()) {
                    Text("Buscá un producto o seleccioná una categoría.", color = Zinc400)
                } else {
                    val heading = if (search.isBlank()) selectedCategory?.name else "Todas las categorías"
                    Text("$heading · ${visibleItems.size} ${if (visibleItems.size == 1) "producto" else "productos"}", color = KomandaTokens.TextPrimary)
                    if (visibleItems.isEmpty() && !isLoading) Text("No se encontraron productos.", color = Zinc400)
                    visibleItems.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                val category = if (search.isBlank()) null else categories.find { it.id == item.categoryId }?.name
                                Text(listOfNotNull(item.name, category).joinToString(" · "), color = KomandaTokens.TextPrimary, fontWeight = FontWeight.Medium)
                                val saleType = if (item.itemType == "weighted") "por kg · PLU ${item.barcode.orEmpty()}" else "por unidad"
                                Text("$${item.price} $saleType · ${catalogStatusLabel(item.status)}", color = Zinc400, fontSize = 14.sp)
                            }
                            TextButton(onClick = { editingItemId = item.id }, enabled = !isLoading) {
                                Text("Editar", color = KomandaTokens.AccentTertiary)
                            }
                        }
                    }
                }
            }
        }

        // Drafts / publish
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, KomandaTokens.Border, RoundedCornerShape(24.dp)),
            colors = CardDefaults.cardColors(containerColor = Zinc900),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Borradores pendientes",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = KomandaTokens.TextPrimary
                        )
                        Text(
                            text = "${draftItems.size} productos · ${draftCategories.size} categorías sin publicar",
                            fontSize = 12.sp,
                            color = Zinc400
                        )
                    }
                    Button(
                        onClick = {
                            scope.launch { espressoManager.publishDrafts() }
                        },
                        enabled = !isLoading && (draftItems.isNotEmpty() || draftCategories.isNotEmpty()),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KomandaTokens.AccentTertiary,
                            contentColor = KomandaTokens.AccentPrimary
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Zinc950, modifier = Modifier.size(18.dp))
                        } else {
                            Text("Publicar borradores", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        }
                    }
                }

                if (draftItems.isEmpty() && draftCategories.isEmpty()) {
                    Text(
                        text = "No hay borradores pendientes. Los productos y categorías que cargues quedarán acá hasta que los publiques.",
                        fontSize = 12.sp,
                        color = Zinc400
                    )
                } else {
                    draftCategories.forEach { category ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Zinc950,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Categoría · ${category.name}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = KomandaTokens.AccentTertiary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    draftItems.forEach { item ->
                        val categoryName = categories.find { it.id == item.categoryId }?.name ?: "Sin categoría"
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Zinc950,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${item.name} · $categoryName",
                                    fontSize = 12.sp,
                                    color = Zinc300,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "$${item.price}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Emerald600
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bulk rows
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, KomandaTokens.Border, RoundedCornerShape(24.dp)),
            colors = CardDefaults.cardColors(containerColor = Zinc900),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Productos a cargar (${rows.size})", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = KomandaTokens.TextPrimary)
                         Text(
                             selectedCategory?.let { "Destino: ${it.name}. Se guardan como borrador." }
                                 ?: "Elegí arriba la categoría donde querés cargar los productos.",
                             fontSize = 12.sp, color = Zinc400
                         )
                    }
                    Button(
                        onClick = { rows.add(EditableProductRow()) },
                        colors = ButtonDefaults.buttonColors(containerColor = KomandaTokens.SurfacePill, contentColor = KomandaTokens.TextPrimary),
                        border = androidx.compose.foundation.BorderStroke(1.dp, KomandaTokens.Border),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Agregar fila", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                rows.forEachIndexed { index, row ->
                    BulkProductRowEditor(
                        index = index,
                        row = row,
                        canRemove = rows.size > 1,
                        onChange = { updated -> rows[index] = updated },
                        onRemove = { rows.removeAt(index) },
                        onScanBarcode = { scanningRowId = row.localId }
                    )
                }

                if (!formError.isNullOrBlank()) {
                    Text(formError ?: "", color = Color(0xFFF87171), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total en catálogo: ${items.size} productos",
                        fontSize = 12.sp,
                        color = Zinc400
                    )
                    Spacer(modifier = Modifier.width(20.dp))
                    Button(
                        onClick = {
                            formError = null
                            scope.launch {
                                 val categoryId = selectedCategory?.id ?: return@launch

                                val bulkRows = rows.map { editable ->
                                    BulkProductRow(
                                        name = editable.name,
                                        price = editable.price,
                                        itemType = editable.itemType,
                                        barcode = editable.barcode,
                                        trackStock = if (editable.itemType == "weighted") false else editable.trackStock,
                                        stockQuantity = if (editable.itemType == "weighted") 0 else (editable.stockQuantity.toIntOrNull() ?: 0)
                                    )
                                }
                                val result = espressoManager.bulkCreateItems(bulkRows, categoryId)
                                if (result.createdCount > 0) {
                                    rows.clear()
                                    rows.add(EditableProductRow())
                                }
                                if (result.failedRows.isNotEmpty()) {
                                    formError = result.failedRows.joinToString(separator = " · ") { (rowIndex, reason) ->
                                        "Fila ${rowIndex + 1}: $reason"
                                    }
                                }
                            }
                        },
                         enabled = !isLoading && selectedCategory != null && selectedCategory.status != "archived",
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KomandaTokens.AccentTertiary,
                            contentColor = KomandaTokens.AccentPrimary
                        ),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(color = Zinc950, modifier = Modifier.size(18.dp))
                        } else {
                            Text("Cargar ${rows.size} producto(s)", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }

    if (showNewCategory) {
        var name by remember { mutableStateOf("") }
        CatalogEditDialog(
            title = "Nueva categoría",
            confirmLabel = "Crear borrador",
            canSave = name.isNotBlank(),
            onClose = { showNewCategory = false },
            onSave = {
                val created = espressoManager.createCategory(name)
                if (created == null) espressoManager.statusMessage.value ?: "No se pudo crear la categoría."
                else {
                    selectedCategoryId = created.id
                    search = ""
                    formError = null
                    null
                }
            }
        ) { saving ->
            Text("La categoría quedará como borrador hasta que la publiques.", color = Zinc400)
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Nombre de la categoría") },
                singleLine = true, enabled = !saving, colors = darkFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        }
    }

    items.firstOrNull { it.id == editingItemId }?.let { item ->
        val original = remember(item.id, item.version) {
            EditableProductRow(
                localId = item.id, name = item.name, price = item.price,
                itemType = item.itemType, barcode = item.barcode.orEmpty()
            )
        }
        var row by remember(original, item.version) { mutableStateOf(original) }
        var categoryId by remember(item.id, item.version) { mutableStateOf(item.categoryId) }
        var scanning by remember(item.id) { mutableStateOf(false) }
        val weighted = row.itemType == "weighted"
        val destinations = categories.filter {
            it.id == item.categoryId || (it.status != "archived" && (item.status != "active" || it.status == "active"))
        }
        CatalogEditDialog(
            title = "Editar producto",
            confirmLabel = "Guardar cambios",
            canSave = row.name.isNotBlank() && row.price.isNotBlank() && categoryId != null &&
                (row != original || categoryId != item.categoryId),
            onClose = { editingItemId = null },
            onSave = {
                espressoManager.editCatalogItem(item, row.name, row.price, categoryId.orEmpty(), row.itemType, row.barcode)
            }
        ) { saving ->
            OutlinedTextField(
                value = row.name, onValueChange = { row = row.copy(name = it) }, label = { Text("Nombre del producto") },
                singleLine = true, enabled = !saving, colors = darkFieldColors(), modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Vender por peso", color = KomandaTokens.TextPrimary, modifier = Modifier.weight(1f))
                Switch(
                    checked = weighted, enabled = !saving,
                    onCheckedChange = { row = row.copy(itemType = if (it) "weighted" else "unit") }
                )
            }
            if (weighted && item.itemType != "weighted" && (item.trackStock || item.stockQuantity > 0 || item.isGeneric)) {
                Text("Al guardar se quitará el modo genérico y se pondrá en cero el stock por unidad.", color = Zinc400)
            }
            OutlinedTextField(
                value = row.barcode, onValueChange = { row = row.withBarcodeInput(it) },
                label = { Text(if (weighted) "PLU de balanza (1 a 5 dígitos)" else "Código de barras") },
                singleLine = true, enabled = !saving, colors = darkFieldColors(), modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    IconButton(onClick = { scanning = true }, enabled = !saving) {
                        Icon(Icons.Default.QrCodeScanner, "Escanear código con la cámara", tint = KomandaTokens.AccentTertiary)
                    }
                }
            )
            OutlinedTextField(
                value = row.price, onValueChange = { row = row.copy(price = it) },
                label = { Text(if (weighted) "Precio de referencia por kg" else "Precio") },
                singleLine = true, enabled = !saving, colors = darkFieldColors(), modifier = Modifier.fillMaxWidth()
            )
            if (weighted) Text("Al escanear se cobra el importe de la etiqueta.", color = Zinc400, fontSize = 14.sp)
            CategoryDropdown(
                categories = destinations.map { it.id to if (it.status == "active") it.name else "${it.name} · ${catalogStatusLabel(it.status)}" },
                selectedId = categoryId,
                onSelect = { categoryId = it },
                modifier = Modifier.fillMaxWidth(),
                label = "Mover a categoría",
                enabled = !saving
            )
            if (item.status == "active") Text("Los productos activos solo se pueden mover a categorías publicadas.", color = Zinc400, fontSize = 14.sp)
        }
        if (scanning) {
            BarcodeScannerDialog(
                onDismiss = { scanning = false },
                onBarcodeScanned = { code ->
                    row = row.withBarcode(code.trim())
                    scanning = false
                }
            )
        }
    }

    val scanningRow = rows.firstOrNull { it.localId == scanningRowId }
    if (scanningRow != null) {
        BarcodeScannerDialog(
            onDismiss = { scanningRowId = null },
            onBarcodeScanned = { code ->
                val rowIndex = rows.indexOfFirst { it.localId == scanningRow.localId }
                if (rowIndex >= 0) {
                    rows[rowIndex] = rows[rowIndex].withBarcode(code.trim())
                }
                scanningRowId = null
            }
        )
    }
}

private fun catalogStatusLabel(status: String): String = when (status) {
    "active" -> "Publicado"
    "draft" -> "Borrador"
    "unavailable" -> "Pausado"
    "archived" -> "Archivado"
    else -> status
}

@Composable
private fun CatalogEditDialog(
    title: String,
    confirmLabel: String,
    canSave: Boolean,
    onClose: () -> Unit,
    onSave: suspend () -> String?,
    content: @Composable (Boolean) -> Unit
) {
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!saving) onClose() },
        containerColor = Zinc900,
        titleContentColor = KomandaTokens.TextPrimary,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content(saving)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && canSave,
                onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            error = onSave()
                            if (error == null) onClose()
                        } finally {
                            saving = false
                        }
                    }
                }
            ) { Text(if (saving) "Guardando…" else confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !saving) { Text("Cancelar") } }
    )
}

@Composable
private fun BulkProductRowEditor(
    index: Int,
    row: EditableProductRow,
    canRemove: Boolean,
    onChange: (EditableProductRow) -> Unit,
    onRemove: () -> Unit,
    onScanBarcode: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Zinc950,
        border = androidx.compose.foundation.BorderStroke(1.dp, Zinc800),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = Zinc800, modifier = Modifier.size(26.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("${index + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Zinc300)
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text("Fila ${index + 1}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Zinc300)
                Spacer(modifier = Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Balanza (PLU)", fontSize = 12.sp, color = Zinc400)
                    Spacer(modifier = Modifier.width(6.dp))
                    Switch(
                        checked = row.itemType == "weighted",
                        onCheckedChange = { isWeighted ->
                            onChange(
                                row.copy(
                                    itemType = if (isWeighted) "weighted" else "unit",
                                    trackStock = if (isWeighted) false else row.trackStock,
                                    barcode = if (isWeighted && row.barcode.isNotBlank()) {
                                        ScaleBarcodeParser.normalizePlu(row.barcode).ifBlank { row.barcode }
                                    } else {
                                        row.barcode
                                    }
                                )
                            )
                        }
                    )
                    if (row.itemType == "unit") {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Controlar stock", fontSize = 12.sp, color = Zinc400)
                        Spacer(modifier = Modifier.width(6.dp))
                        Switch(
                            checked = row.trackStock,
                            onCheckedChange = { onChange(row.copy(trackStock = it)) }
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = onRemove,
                        enabled = canRemove
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Eliminar fila",
                            tint = if (canRemove) Color(0xFFF87171) else Zinc700
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = row.name,
                    onValueChange = { onChange(row.copy(name = it)) },
                    label = { Text("Nombre del producto") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.weight(2f)
                )
                OutlinedTextField(
                    value = row.price,
                    onValueChange = { onChange(row.copy(price = it)) },
                    label = { Text(if (row.itemType == "weighted") "Precio ref. / kg" else "Precio") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = row.barcode,
                    onValueChange = { onChange(row.withBarcodeInput(it)) },
                    label = { Text(if (row.itemType == "weighted") "PLU (5 dígitos)" else "Código (opcional)") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    trailingIcon = {
                        IconButton(onClick = onScanBarcode) {
                            Icon(
                                Icons.Default.QrCodeScanner,
                                contentDescription = "Escanear código con la cámara",
                                tint = KomandaTokens.AccentTertiary
                            )
                        }
                    },
                    modifier = Modifier.weight(1.2f)
                )
                if (row.itemType == "unit" && row.trackStock) {
                    OutlinedTextField(
                        value = row.stockQuantity,
                        onValueChange = { onChange(row.copy(stockQuantity = it)) },
                        label = { Text("Stock") },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdown(
    categories: List<Pair<String, String>>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Categoría",
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = categories.find { it.first == selectedId }?.second ?: "Seleccionar categoría"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            enabled = enabled,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = darkFieldColors(),
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Zinc900)
        ) {
            categories.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name, color = Color.White) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Zinc950,
    unfocusedContainerColor = Zinc950,
    focusedBorderColor = KomandaTokens.AccentTertiary,
    unfocusedBorderColor = Zinc800,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = KomandaTokens.AccentTertiary,
    unfocusedLabelColor = Zinc400,
    cursorColor = KomandaTokens.AccentTertiary
)

@Composable
private fun OwnerOnlyNotice(title: String, description: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Zinc950)
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Zinc800, RoundedCornerShape(12.dp)),
            colors = CardDefaults.cardColors(containerColor = Zinc900),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = Zinc400, modifier = Modifier.size(40.dp))
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    description,
                    fontSize = 13.sp,
                    color = Zinc400,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}
