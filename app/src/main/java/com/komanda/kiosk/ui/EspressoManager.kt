package com.komanda.kiosk.ui

import android.util.Log
import com.komanda.kiosk.core.model.TicketItem
import com.komanda.kiosk.core.model.TicketPayload
import com.komanda.kiosk.core.model.TicketSummary
import com.komanda.kiosk.core.network.BarcodeLookupResponseDto
import com.komanda.kiosk.core.network.BarcodeSuggestionDto
import com.komanda.kiosk.core.network.DiscountSummary
import com.komanda.kiosk.core.network.NewDiscount
import com.komanda.kiosk.core.network.CashShiftDto
import com.komanda.kiosk.core.network.CatalogCategoryDto
import com.komanda.kiosk.core.network.CatalogItemDto
import com.komanda.kiosk.core.network.CloseCashShiftRequest
import com.komanda.kiosk.core.network.CreateCategoryRequest
import com.komanda.kiosk.core.network.CreateCatalogItemRequest
import com.komanda.kiosk.core.network.CreateDirectOrderRequest
import com.komanda.kiosk.core.network.DashboardAnalyticsDto
import com.komanda.kiosk.core.network.DirectOrderCustomerRequest
import com.komanda.kiosk.core.network.DirectOrderItemRequest
import com.komanda.kiosk.core.network.KioskDiscountPreviewRequest
import com.komanda.kiosk.core.network.KioskDiscountPreviewResponse
import com.komanda.kiosk.core.network.KioskPaymentCustomerRequest
import com.komanda.kiosk.core.network.KioskPaymentItemRequest
import com.komanda.kiosk.core.network.KioskPaymentSessionRequest
import com.komanda.kiosk.core.network.KioskPaymentSessionResponse
import com.komanda.kiosk.core.network.KioskPaymentStatusResponse
import com.komanda.kiosk.core.network.KomandaApi
import com.komanda.kiosk.core.network.OpenCashShiftRequest
import com.komanda.kiosk.core.network.UpdateCatalogCategoryRequest
import com.komanda.kiosk.core.network.UpdateCatalogItemRequest
import com.komanda.kiosk.core.network.VerifyStaffRequest
import com.komanda.kiosk.hardware.printing.PrinterRouter
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class StaffSession(
    val userId: String,
    val role: String,
    val operatorEmail: String,
    val authenticatedAtMillis: Long = System.currentTimeMillis(),
    val lastActivityAtMillis: Long = System.currentTimeMillis()
)

data class ScannedProductFeedback(
    val productName: String,
    val price: String,
    val quantityInCart: Int,
    val barcode: String? = null,
    val categoryName: String? = null,
    val isWeighted: Boolean = false,
    val scannedAtMillis: Long = System.currentTimeMillis()
)

data class ScaleBarcodeData(
    val pluCode: String,
    val subtotalCents: Int
) {
    val calculatedSubtotal: Double get() = subtotalCents / 100.0
    val calculatedSubtotalFormatted: String get() = BigDecimal.valueOf(subtotalCents.toLong(), 2).toPlainString()
}

object ScaleBarcodeParser {
    private val SCALE_EAN13_REGEX = Regex("2[0-9]{12}")
    private val EXTENDED_EXPRESS_REGEX = Regex("22[0-9]{12,13}")

    fun isScalePrefix(barcode: String, tenantPreset: String? = "express_retail"): Boolean {
        val clean = barcode.trim()
        return SCALE_EAN13_REGEX.matches(clean) ||
            (tenantPreset == "express_retail" && EXTENDED_EXPRESS_REGEX.matches(clean))
    }

    fun isIncompleteExpressLabel(code: String, tenantPreset: String?): Boolean =
        tenantPreset != "gastronomy" && code.startsWith("22") && code.length == 13

    fun normalizePlu(code: String): String {
        val clean = code.trim()
        if (isScalePrefix(clean)) return parse(clean)?.pluCode.orEmpty()
        if (clean.length !in 1..5 || clean.any { it !in '0'..'9' }) return ""
        return clean.padStart(5, '0').takeUnless { it == "00000" }.orEmpty()
    }

    fun parse(barcode: String, tenantPreset: String? = "express_retail"): ScaleBarcodeData? {
        val clean = barcode.trim()
        if (!isScalePrefix(clean, tenantPreset) || isIncompleteExpressLabel(clean, tenantPreset)) return null
        val pluCode = clean.substring(2, 7)
        if (pluCode == "00000") return null

        // Extended Express labels carry 7 or 8 digits of cents after the PLU, including the last digit.
        if (clean.length > 13) {
            val cents = clean.substring(7).toInt()
            return if (cents > 0) ScaleBarcodeData(pluCode, cents) else null
        }

        val digits = clean.map { it.digitToInt() }
        val sum = digits.take(12).mapIndexed { idx, d ->
            d * if (idx % 2 == 0) 1 else 3
        }.sum()
        val expectedCheck = (10 - (sum % 10)) % 10
        if (expectedCheck != digits[12]) return null

        val amountInt = clean.substring(7, 12).toIntOrNull() ?: return null
        if (amountInt <= 0) return null

        return ScaleBarcodeData(pluCode, amountInt * 100)
    }
}

data class BulkProductRow(
    val name: String,
    val price: String,
    val itemType: String = "unit",
    val barcode: String? = null,
    val trackStock: Boolean = false,
    val stockQuantity: Int = 0
)

data class BulkCreateResult(
    val createdCount: Int,
    val failedRows: List<Pair<Int, String>>
)

data class PublishDraftsResult(
    val publishedCategories: Int,
    val publishedItems: Int,
    val errors: List<String>
)

enum class AnalyticsRangePreset(val label: String) {
    TODAY("Hoy"),
    LAST_7_DAYS("Últimos 7 días"),
    LAST_30_DAYS("Últimos 30 días"),
    THIS_MONTH("Este mes")
}

class EspressoManager(
    val tenantId: String,
    val tenantName: String,
    private val api: KomandaApi,
    private val printerRouter: PrinterRouter? = null,
    private val attemptStore: CheckoutAttemptStore? = null,
    private val tenantPreset: String? = "express_retail"
) {
    private val tag = "EspressoManager"

    private val _categories = MutableStateFlow<List<CatalogCategoryDto>>(emptyList())
    val categories: StateFlow<List<CatalogCategoryDto>> = _categories.asStateFlow()

    private val _items = MutableStateFlow<List<CatalogItemDto>>(emptyList())
    val items: StateFlow<List<CatalogItemDto>> = _items.asStateFlow()

    private val _backofficeItems = MutableStateFlow<List<CatalogItemDto>>(emptyList())
    val backofficeItems: StateFlow<List<CatalogItemDto>> = _backofficeItems.asStateFlow()

    private fun replaceCatalogItems(items: List<CatalogItemDto>) {
        _backofficeItems.value = items
        _items.value = items.filter { it.status == "active" || it.status == "draft" }
    }

    private fun saveCatalogItem(item: CatalogItemDto) {
        val current = _backofficeItems.value
        replaceCatalogItems(
            if (current.any { it.id == item.id }) current.map { if (it.id == item.id) item else it }
            else current + item
        )
    }

    private val _cart = MutableStateFlow<List<EspressoCartLine>>(emptyList())
    val cart: StateFlow<List<EspressoCartLine>> = _cart.asStateFlow()

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _activeShift = MutableStateFlow<CashShiftDto?>(null)
    val activeShift: StateFlow<CashShiftDto?> = _activeShift.asStateFlow()

    private val _pendingLookup = MutableStateFlow<Pair<String, BarcodeSuggestionDto?>?>(null)
    val pendingLookup: StateFlow<Pair<String, BarcodeSuggestionDto?>?> = _pendingLookup.asStateFlow()

    private val _conversionItem = MutableStateFlow<CatalogItemDto?>(null)
    val conversionItem = _conversionItem.asStateFlow()

    private val _pendingDraft = MutableStateFlow<CatalogItemDto?>(null)
    val pendingDraft: StateFlow<CatalogItemDto?> = _pendingDraft.asStateFlow()

    private val _activeQrSession = MutableStateFlow<KioskPaymentSessionResponse?>(null)
    private var qrAttempt: CheckoutAttempt? = null
    private var startingQr = false
    private var cancellingQr = false
    private val _qrNotice = MutableStateFlow<String?>(null)
    val qrNotice = _qrNotice.asStateFlow()
    val activeQrSession: StateFlow<KioskPaymentSessionResponse?> = _activeQrSession.asStateFlow()

    private val _approvedPayment = MutableStateFlow<KioskPaymentStatusResponse?>(null)
    val approvedPayment: StateFlow<KioskPaymentStatusResponse?> = _approvedPayment.asStateFlow()

    private val _activeStaffSession = MutableStateFlow<StaffSession?>(null)
    val activeStaffSession: StateFlow<StaffSession?> = _activeStaffSession.asStateFlow()

    private val _lastScannedProduct = MutableStateFlow<ScannedProductFeedback?>(null)
    val lastScannedProduct: StateFlow<ScannedProductFeedback?> = _lastScannedProduct.asStateFlow()

    private val _analytics = MutableStateFlow<DashboardAnalyticsDto?>(null)
    val analytics: StateFlow<DashboardAnalyticsDto?> = _analytics.asStateFlow()

    private val _analyticsPreset = MutableStateFlow(AnalyticsRangePreset.LAST_7_DAYS)
    val analyticsPreset: StateFlow<AnalyticsRangePreset> = _analyticsPreset.asStateFlow()

    private val _isAnalyticsLoading = MutableStateFlow(false)
    val isAnalyticsLoading: StateFlow<Boolean> = _isAnalyticsLoading.asStateFlow()

    private val _analyticsError = MutableStateFlow<String?>(null)
    val analyticsError: StateFlow<String?> = _analyticsError.asStateFlow()

    private val _discountPreview = MutableStateFlow<KioskDiscountPreviewResponse?>(null)
    val discountPreview: StateFlow<KioskDiscountPreviewResponse?> = _discountPreview.asStateFlow()

    private val _isDiscountPreviewLoading = MutableStateFlow(false)
    val isDiscountPreviewLoading: StateFlow<Boolean> = _isDiscountPreviewLoading.asStateFlow()

    private val _discountError = MutableStateFlow<String?>(null)
    val discountError: StateFlow<String?> = _discountError.asStateFlow()

    private val staffSessionInactivityTimeoutMillis = 10 * 60 * 1000L // 10 minutes

    fun isStaffSessionActive(): Boolean {
        val session = _activeStaffSession.value ?: return false
        val now = System.currentTimeMillis()
        if (now - session.lastActivityAtMillis > staffSessionInactivityTimeoutMillis) {
            endStaffSession(reason = "Sesión de carga cerrada por inactividad (10 minutos).")
            return false
        }
        return true
    }

    fun startStaffSession(userId: String, role: String, email: String) {
        val now = System.currentTimeMillis()
        _activeStaffSession.value = StaffSession(
            userId = userId,
            role = role,
            operatorEmail = email,
            authenticatedAtMillis = now,
            lastActivityAtMillis = now
        )
        _statusMessage.value = null
    }

    fun touchStaffActivity() {
        val current = _activeStaffSession.value ?: return
        _activeStaffSession.value = current.copy(lastActivityAtMillis = System.currentTimeMillis())
    }

    fun endStaffSession(reason: String = "Modo Carga finalizado. Terminal lista para clientes.") {
        _activeStaffSession.value = null
        _statusMessage.value = reason
    }

    val totalAmount: Double
        get() = _cart.value.sumOf { it.lineTotal }

    suspend fun loadCashShift() {
        try {
            val res = api.getCurrentCashShift(tenantId)
            if (res.isSuccessful && res.body() != null) {
                _activeShift.value = res.body()!!.data
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to load current cash shift", e)
        }
    }

    suspend fun openCashShift(amount: String, notes: String? = null): Boolean {
        _isLoading.value = true
        try {
            val formatted = if (amount.contains(".")) amount else "$amount.00"
            val res = api.openCashShift(tenantId, OpenCashShiftRequest(openingBalance = formatted, notes = notes))
            if (res.isSuccessful && res.body() != null) {
                _activeShift.value = res.body()!!
                _statusMessage.value = "Caja abierta con fondo inicial de $$formatted"
                return true
            } else {
                _statusMessage.value = "No se pudo abrir la caja."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to open cash shift", e)
            _statusMessage.value = "Error al abrir la caja."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    suspend fun closeCashShift(closingBalance: String, notes: String? = null): Boolean {
        val current = _activeShift.value ?: return false
        _isLoading.value = true
        try {
            val formatted = if (closingBalance.contains(".")) closingBalance else "$closingBalance.00"
            val res = api.closeCashShift(tenantId, current.id, CloseCashShiftRequest(closingBalance = formatted, notes = notes))
            if (res.isSuccessful) {
                _activeShift.value = null
                _statusMessage.value = "Caja cerrada y arqueo completado."
                return true
            } else {
                _statusMessage.value = "No se pudo cerrar la caja."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to close cash shift", e)
            _statusMessage.value = "Error al cerrar la caja."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    suspend fun loadCatalog(): Boolean {
        _isLoading.value = true
        try {
            val catRes = api.listCategories(tenantId)
            val loadedCategories = catRes.body()
            if (catRes.isSuccessful && loadedCategories != null) {
                _categories.value = loadedCategories.data
            }

            val itemRes = api.listItems(tenantId)
            if (itemRes.isSuccessful && itemRes.body() != null) {
                replaceCatalogItems(itemRes.body()!!.data)
                return catRes.isSuccessful && loadedCategories != null
            } else {
                _statusMessage.value = "No se pudieron cargar los productos del catálogo."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to load catalog", e)
            _statusMessage.value = "Error al cargar el catálogo."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    suspend fun loadAnalytics(
        preset: AnalyticsRangePreset = _analyticsPreset.value,
        source: String = "all"
    ) {
        _analyticsPreset.value = preset
        _isAnalyticsLoading.value = true
        _analyticsError.value = null
        try {
            val (from, to, granularity) = buildAnalyticsRange(preset)
            val res = api.getDashboardAnalytics(
                tenantId = tenantId,
                from = from,
                to = to,
                granularity = granularity,
                source = source
            )
            if (res.isSuccessful && res.body() != null) {
                _analytics.value = res.body()
            } else if (res.code() == 403) {
                _analyticsError.value = "Las analíticas están disponibles solo para el rol Propietario."
            } else {
                _analyticsError.value = "No se pudieron cargar las analíticas (HTTP ${res.code()})."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to load analytics", e)
            _analyticsError.value = "Error de conexión al cargar las analíticas."
        } finally {
            _isAnalyticsLoading.value = false
        }
    }

    private fun buildAnalyticsRange(preset: AnalyticsRangePreset): Triple<String, String, String> {
        val now = Calendar.getInstance()
        val to = now.time
        val from = Calendar.getInstance().apply {
            when (preset) {
                AnalyticsRangePreset.TODAY -> {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                AnalyticsRangePreset.LAST_7_DAYS -> {
                    time = to
                    add(Calendar.DAY_OF_YEAR, -7)
                }
                AnalyticsRangePreset.LAST_30_DAYS -> {
                    time = to
                    add(Calendar.DAY_OF_YEAR, -30)
                }
                AnalyticsRangePreset.THIS_MONTH -> {
                    time = to
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }
        }.time

        val granularity = if (preset == AnalyticsRangePreset.TODAY) "hour" else "day"
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return Triple(formatter.format(from), formatter.format(to), granularity)
    }

    suspend fun bulkCreateItems(
        rows: List<BulkProductRow>,
        categoryId: String
    ): BulkCreateResult {
        val cleanCategoryId = categoryId.trim()
        if (cleanCategoryId.isBlank()) {
            _statusMessage.value = "Debe seleccionar una categoría."
            return BulkCreateResult(createdCount = 0, failedRows = rows.indices.map { it to "Categoría inválida" })
        }
        val validRows = rows.withIndex().filter { it.value.name.isNotBlank() || it.value.price.isNotBlank() }
        if (validRows.isEmpty()) {
            _statusMessage.value = "Agregá al menos un producto para cargar."
            return BulkCreateResult(createdCount = 0, failedRows = emptyList())
        }

        _isLoading.value = true
        touchStaffActivity()
        val failed = mutableListOf<Pair<Int, String>>()
        var createdCount = 0
        try {
            validRows.forEach { (index, row) ->
                val cleanName = row.name.trim()
                val formattedPrice = normalizePriceString(row.price)
                when {
                    cleanName.isBlank() -> {
                        failed.add(index to "Nombre obligatorio")
                        return@forEach
                    }
                    formattedPrice == null -> {
                        failed.add(index to "Precio inválido")
                        return@forEach
                    }
                }

                val normalizedBarcode = row.barcode?.trim()?.ifBlank { null }?.let { rawCode ->
                    if (row.itemType == "weighted") {
                        ScaleBarcodeParser.normalizePlu(rawCode).ifBlank { null }
                    } else {
                        rawCode
                    }
                }
                if (row.itemType == "weighted" && normalizedBarcode.isNullOrBlank()) {
                    failed.add(index to "Código PLU numérico válido obligatorio para balanza")
                    return@forEach
                }
                if (row.itemType == "unit" && ScaleBarcodeParser.isScalePrefix(normalizedBarcode.orEmpty(), tenantPreset)) {
                    failed.add(index to "Revisá la etiqueta de balanza y su PLU.")
                    return@forEach
                }

                val request = CreateCatalogItemRequest(
                    categoryId = cleanCategoryId,
                    name = cleanName,
                    price = formattedPrice,
                    itemType = row.itemType,
                    barcode = normalizedBarcode,
                    isGeneric = false,
                    genericIcon = null,
                    trackStock = if (row.itemType == "weighted") false else row.trackStock,
                    stockQuantity = if (row.itemType == "weighted") 0 else row.stockQuantity.coerceAtLeast(0),
                    status = "draft"
                )

                try {
                    val res = api.createCatalogItem(tenantId, request)
                    val body = res.body()
                    if (res.isSuccessful && body != null) {
                        saveCatalogItem(body)
                        createdCount++
                    } else {
                        failed.add(index to "Error del servidor (HTTP ${res.code()})")
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Failed to create bulk item $index", e)
                    failed.add(index to "Error de red")
                }
            }

            _statusMessage.value = if (failed.isEmpty()) {
                "¡$createdCount productos guardados como borrador! Publicalos desde esta misma solapa."
            } else {
                "$createdCount borradores creados, ${failed.size} con error."
            }
        } finally {
            _isLoading.value = false
        }
        return BulkCreateResult(createdCount = createdCount, failedRows = failed)
    }

    suspend fun publishDrafts(): PublishDraftsResult = publishDraftsFor(null)

    private suspend fun publishDraftsFor(item: CatalogItemDto?): PublishDraftsResult {
        val draftCategories = _categories.value.filter {
            it.status == "draft" && (item == null || it.id == item.categoryId)
        }
        val draftItems = _items.value.filter {
            it.status == "draft" && (item == null || it.id == item.id)
        }
        if (draftCategories.isEmpty() && draftItems.isEmpty()) {
            _statusMessage.value = "No hay borradores pendientes de publicación."
            return PublishDraftsResult(0, 0, emptyList())
        }

        _isLoading.value = true
        touchStaffActivity()
        val errors = mutableListOf<String>()
        val activeCategoryIds = _categories.value
            .filter { it.status == "active" }
            .map { it.id }
            .toMutableSet()
        var publishedCategories = 0
        var publishedItems = 0

        try {
            for (category in draftCategories) {
                try {
                    val res = api.updateCatalogCategory(
                        tenantId = tenantId,
                        categoryId = category.id,
                        ifMatch = category.version.toString(),
                        body = UpdateCatalogCategoryRequest(
                            status = "active",
                            version = category.version
                        )
                    )
                    val updated = res.body()
                    if (res.isSuccessful && updated != null) {
                        _categories.value = _categories.value.map {
                            if (it.id == updated.id) updated else it
                        }
                        activeCategoryIds.add(updated.id)
                        publishedCategories++
                    } else {
                        errors.add("Categoría ${category.name}: error HTTP ${res.code()}")
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Failed to publish category ${category.id}", e)
                    errors.add("Categoría ${category.name}: error de red")
                }
            }

            for (item in draftItems) {
                val categoryId = item.categoryId
                if (categoryId == null || categoryId !in activeCategoryIds) {
                    errors.add("Producto ${item.name}: su categoría todavía no está publicada")
                    continue
                }
                try {
                    val res = api.updateCatalogItem(
                        tenantId = tenantId,
                        itemId = item.id,
                        ifMatch = item.version.toString(),
                        body = UpdateCatalogItemRequest(
                            itemType = item.itemType,
                            status = "active",
                            version = item.version
                        )
                    )
                    val updated = res.body()
                    if (res.isSuccessful && updated != null) {
                        saveCatalogItem(updated)
                        publishedItems++
                    } else {
                        errors.add("Producto ${item.name}: error HTTP ${res.code()}")
                    }
                } catch (e: Exception) {
                    Log.e(tag, "Failed to publish item ${item.id}", e)
                    errors.add("Producto ${item.name}: error de red")
                }
            }

            _statusMessage.value = when {
                errors.isEmpty() -> "¡Publicación completa! $publishedCategories categorías y $publishedItems productos activos."
                else -> "$publishedCategories categorías y $publishedItems productos publicados, ${errors.size} con error."
            }
        } finally {
            _isLoading.value = false
        }

        return PublishDraftsResult(publishedCategories, publishedItems, errors)
    }

    fun selectCategory(categoryId: String?) {
        _selectedCategoryId.value = categoryId
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    suspend fun confirmScaleConversion(): String? {
        val item = _conversionItem.value ?: return null
        val label = _pendingLookup.value?.first?.let { ScaleBarcodeParser.parse(it, tenantPreset) } ?: return null
        if (!isStaffSessionActive() || _activeStaffSession.value?.role != "owner") {
            return "Ingresá como propietario para actualizar el producto."
        }
        if (_isLoading.value) return null
        _isLoading.value = true
        try {
            val res = api.updateCatalogItem(
                tenantId, item.id, item.version.toString(),
                UpdateCatalogItemRequest(itemType = "weighted", barcode = label.pluCode, version = item.version)
            )
            val updated = res.body()
            if (!res.isSuccessful || updated == null) {
                return when (res.code()) {
                    409, 412 -> "El producto cambió. Cancelá y volvé a escanear la etiqueta."
                    else -> "No se pudo actualizar el producto. Volvé a intentarlo."
                }
            }
            saveCatalogItem(updated)
            dismissPendingLookup()
            addToCart(updated, fromScan = true, scaleLabel = label)
            return null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "Error de conexión. Volvé a escanear para verificar el cambio."
        } finally {
            _isLoading.value = false
        }
    }

    fun dismissPendingLookup() {
        _conversionItem.value = null
        _pendingLookup.value = null
    }

    fun dismissPendingDraft() {
        _pendingDraft.value = null
    }

    suspend fun publishPendingDraft(): String? {
        val draft = _pendingDraft.value ?: return null
        if (_isLoading.value) return null
        if (!isStaffSessionActive() || _activeStaffSession.value?.role != "owner") {
            return "Ingresá con la cuenta del propietario para publicar el producto."
        }
        if (!loadCatalog()) return "No pudimos actualizar el catálogo. Volvé a intentar."
        if (_pendingDraft.value?.id != draft.id) return null
        val current = _backofficeItems.value.find { it.id == draft.id }
            ?: return "El producto ya no está en borrador. Revisalo en el Backoffice."
        when (current.status) {
            "draft" -> {
                val result = publishDraftsFor(current)
                if (result.publishedItems == 0) {
                    return "No pudimos publicar el producto. Revisá su categoría o volvé a intentar."
                }
            }
            "active" -> Unit
            else -> return "El producto ya no está en borrador. Revisalo en el Backoffice."
        }
        dismissPendingDraft()
        _statusMessage.value = "«${current.name}» está publicado y listo para la venta."
        return null
    }

    fun addToCart(
        item: CatalogItemDto,
        fromScan: Boolean = false,
        scaleLabel: ScaleBarcodeData? = null
    ) {
        if (item.status == "draft") {
            _pendingDraft.value = item
            _statusMessage.value = null
            return
        }
        if (item.status != "active") {
            _statusMessage.value = "«${item.name}» no está disponible para la venta. Pedí ayuda al personal."
            return
        }

        val current = _cart.value.toMutableList()
        val isWeightedLine = item.itemType == "weighted" || scaleLabel != null
        if (isWeightedLine) {
            if (scaleLabel == null || scaleLabel.subtotalCents <= 0) {
                _statusMessage.value = "Los productos de balanza requieren escanear una etiqueta con importe válido."
                return
            }
            current.add(
                EspressoCartLine(
                    item = item,
                    quantity = 1,
                    scaleLabel = scaleLabel
                )
            )
        } else {
            val index = current.indexOfFirst { it.item.id == item.id && !it.isWeighted }
            if (index >= 0) {
                val line = current[index]
                current[index] = line.copy(quantity = line.quantity + 1)
            } else {
                current.add(EspressoCartLine(item = item, quantity = 1))
            }
        }
        _cart.value = current
        val displayPrice = scaleLabel?.calculatedSubtotalFormatted ?: item.price
        _statusMessage.value = if (isWeightedLine) {
            "Agregado (Balanza): ${item.name} ($$displayPrice)"
        } else {
            "Agregado: ${item.name}"
        }

        if (fromScan) {
            val quantity = if (isWeightedLine) {
                current.count { it.item.id == item.id }
            } else {
                current.find { it.item.id == item.id && !it.isWeighted }?.quantity ?: 1
            }
            val categoryName = _categories.value.find { it.id == item.categoryId }?.name
            _lastScannedProduct.value = ScannedProductFeedback(
                productName = item.name,
                price = displayPrice,
                quantityInCart = quantity,
                barcode = item.barcode,
                categoryName = categoryName,
                isWeighted = isWeightedLine
            )
        }
    }

    fun clearScannedProductFeedback() {
        _lastScannedProduct.value = null
    }

    fun updateQuantity(targetId: String, delta: Int) {
        val current = _cart.value.toMutableList()
        val index = current.indexOfFirst { it.lineId == targetId || it.item.id == targetId }
        if (index >= 0) {
            val line = current[index]
            if (line.isWeighted) {
                if (delta < 0) {
                    current.removeAt(index)
                    _cart.value = current
                }
                return
            }
            val newQty = line.quantity + delta
            if (newQty <= 0) {
                current.removeAt(index)
            } else {
                current[index] = line.copy(quantity = newQty)
            }
            _cart.value = current
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
    }

    suspend fun onBarcodeScanned(barcode: String) {
        val clean = barcode.trim()
        if (clean.isBlank() || _pendingDraft.value != null || _pendingLookup.value != null) return
        touchStaffActivity()

        // Resolve local scale labels before looking up a unit item or a discount.
        if (ScaleBarcodeParser.isScalePrefix(clean, tenantPreset)) {
            val parsedScale = ScaleBarcodeParser.parse(clean, tenantPreset)
            if (parsedScale == null) {
                _statusMessage.value = if (ScaleBarcodeParser.isIncompleteExpressLabel(clean, tenantPreset)) {
                    "Etiqueta de balanza incompleta. Escaneá los 14 o 15 dígitos."
                } else {
                    "Etiqueta de balanza inválida o con importe cero."
                }
                return
            }
            val localWeighted = _items.value.find {
                it.status == "active" &&
                    it.itemType == "weighted" &&
                    it.barcode != null &&
                    ScaleBarcodeParser.normalizePlu(it.barcode) == parsedScale.pluCode
            }
            if (localWeighted != null) {
                addToCart(
                    item = localWeighted,
                    fromScan = true,
                    scaleLabel = parsedScale
                )
                return
            }

            _isLoading.value = true
            try {
                val res = api.lookupBarcode(tenantId, clean)
                if (res.isSuccessful && res.body() != null) {
                    val body = res.body()!!
                    val item = body.item
                    if (item != null && item.itemType == "weighted") {
                        addToCart(
                            item = item,
                            fromScan = true,
                            scaleLabel = parsedScale
                        )
                    } else {
                        // El lookup de balanza solo devuelve pesables. Consultar el catálogo
                        // antes de ofrecer el alta evita duplicar un código de unidad.
                        val catalog = api.listItems(tenantId)
                        val items = catalog.body()?.data
                        if (!catalog.isSuccessful || items == null) {
                            _statusMessage.value = "No se pudo verificar el catálogo. Volvé a escanear."
                            return
                        }
                        replaceCatalogItems(items)
                        val existing = items.find { it.status != "archived" && it.barcode == parsedScale.pluCode }
                        if (existing?.itemType == "weighted") {
                            addToCart(existing, fromScan = true, scaleLabel = parsedScale)
                            return
                        }
                        _conversionItem.value = existing
                        _pendingLookup.value = Pair(clean, null)
                    }
                } else {
                    _statusMessage.value = "No se pudo verificar la etiqueta. Volvé a escanear."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(tag, "Scale barcode lookup failed", e)
                _statusMessage.value = "No se pudo verificar la etiqueta. Volvé a escanear."
            } finally {
                _isLoading.value = false
            }
            return
        }

        // 1. Fast in-memory lookup (<150ms) for standard unit barcodes
        val localItem = _items.value.find {
            it.barcode == clean && it.status == "active" && it.itemType != "weighted"
        }
        if (localItem != null) {
            addToCart(localItem, fromScan = true)
            return
        }

        // 2. Fallback to API lookup
        _isLoading.value = true
        try {
            val res = api.lookupBarcode(tenantId, clean)
            if (res.isSuccessful && res.body() != null) {
                val body = res.body()!!
                if (body.source == "discount" && body.discountCode != null) {
                    _statusMessage.value = when {
                        _cart.value.isEmpty() -> "Escaneá un producto antes del descuento."
                        applyDiscountCode(body.discountCode) -> "Descuento aplicado: ${body.discountCode}"
                        else -> _discountError.value
                    }
                } else if (body.item != null) {
                    addToCart(body.item, fromScan = true)
                } else if (body.suggestion != null) {
                    _pendingLookup.value = Pair(clean, body.suggestion)
                } else {
                    _pendingLookup.value = Pair(clean, null)
                }
            } else {
                _pendingLookup.value = Pair(clean, null)
            }
        } catch (e: Exception) {
            Log.e(tag, "Barcode lookup failed", e)
            _pendingLookup.value = Pair(clean, null)
        } finally {
            _isLoading.value = false
        }
    }

    private suspend fun <T> discountAdminRequest(call: suspend () -> retrofit2.Response<T>): T {
        check(isStaffSessionActive() && _activeStaffSession.value?.role in setOf("owner", "admin")) {
            "Necesitás una sesión de administrador activa."
        }
        touchStaffActivity()
        val response = call()
        return response.body()?.takeIf { response.isSuccessful }
            ?: error(extractProblemDetail(response) ?: "No se pudo completar la operación (HTTP ${response.code()}).")
    }

    suspend fun listDiscounts(offset: Int) = discountAdminRequest { api.listDiscounts(tenantId, offset) }

    suspend fun createDiscount(input: NewDiscount) = discountAdminRequest { api.createDiscount(tenantId, input) }

    suspend fun setDiscountEpc(discount: DiscountSummary, epc: String) = discountAdminRequest {
        api.setDiscountEpc(tenantId, discount.id, discount.version, mapOf("epc" to epc.trim()))
    }

    suspend fun createCategory(name: String): CatalogCategoryDto? {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return null
        if (_categories.value.any { it.name.equals(cleanName, ignoreCase = true) && it.status != "archived" }) {
            _statusMessage.value = "Ya existe una categoría con ese nombre."
            return null
        }
        _isLoading.value = true
        touchStaffActivity()
        try {
            val res = api.createCategory(tenantId, CreateCategoryRequest(name = cleanName, status = "draft"))
            if (res.isSuccessful && res.body() != null) {
                val created = res.body()!!
                _categories.value = _categories.value + created
                _statusMessage.value = "Categoría «${created.name}» guardada como borrador."
                return created
            } else {
                _statusMessage.value = "Error al crear la categoría."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to create category", e)
            _statusMessage.value = "Error de conexión al crear categoría."
        } finally {
            _isLoading.value = false
        }
        return null
    }

    /** Returns a message for the editor on failure, or null after saving. */
    suspend fun editCatalogItem(
        item: CatalogItemDto,
        name: String,
        price: String,
        categoryId: String,
        itemType: String = item.itemType,
        barcode: String? = item.barcode
    ): String? {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return "Ingresá el nombre del producto."
        val newPrice = if (price.trim() == item.price) null
            else normalizePriceString(price) ?: return "Ingresá un precio válido."
        val code = barcode.orEmpty().trim()
        val newBarcode = when (itemType) {
            "weighted" -> ScaleBarcodeParser.normalizePlu(code).ifBlank {
                return "Ingresá un PLU de 1 a 5 dígitos distinto de cero o escaneá una etiqueta válida."
            }
            "unit" -> {
                if (ScaleBarcodeParser.isScalePrefix(code, tenantPreset) && code != item.barcode) {
                    return "Revisá la etiqueta de balanza y su PLU."
                }
                if (code.isBlank() && !item.barcode.isNullOrBlank()) return "Ingresá el código de reemplazo."
                code.ifBlank { null }
            }
            else -> return "Seleccioná un tipo de venta válido."
        }
        if (itemType != item.itemType && _cart.value.any { it.item.id == item.id }) {
            return "Quitá el producto del carrito antes de cambiar el tipo de venta."
        }
        if (newBarcode != null && newBarcode != item.barcode) {
            val duplicate = _backofficeItems.value.firstOrNull {
                it.id != item.id && it.status != "archived" && it.barcode == newBarcode
            }
            if (duplicate != null) return "El código $newBarcode ya se usa en «${duplicate.name}»."
        }
        val destination = _categories.value.find { it.id == categoryId }
            ?: return "Seleccioná una categoría."
        val moved = destination.id != item.categoryId
        if (moved && destination.status == "archived") return "Elegí una categoría que no esté archivada."
        if (item.status == "active" && destination.status != "active") {
            return "Un producto activo requiere una categoría publicada."
        }

        _isLoading.value = true
        touchStaffActivity()
        try {
            val res = api.updateCatalogItem(
                tenantId = tenantId,
                itemId = item.id,
                ifMatch = item.version.toString(),
                body = UpdateCatalogItemRequest(
                    version = item.version,
                    itemType = itemType,
                    barcode = newBarcode?.takeIf { it != item.barcode || itemType != item.itemType },
                    name = cleanName.takeIf { it != item.name },
                    price = newPrice,
                    categoryId = destination.id.takeIf { moved }
                )
            )
            val updated = res.body()
            if (res.isSuccessful && updated != null) {
                saveCatalogItem(updated)
                _statusMessage.value = if (moved) "«${updated.name}» se movió a «${destination.name}»."
                    else "Cambios guardados en «${updated.name}»."
                return null
            }
            return when (res.code()) {
                403 -> "No tenés permiso para modificar productos."
                409, 412 -> {
                    when (extractProblemDetail(res)) {
                        "Duplicate barcode." -> "Ya existe un producto con ese código o PLU."
                        "Duplicate item name." -> "Ya existe un producto con ese nombre."
                        "Item category must be active." -> "Publicá la categoría antes de guardar el producto."
                        "Item media must be ready." -> "La imagen o el video del producto aún no está listo."
                        else -> {
                            loadCatalog()
                            "No se guardaron los cambios. Revisá la última versión del producto y volvé a intentarlo."
                        }
                    }
                }
                else -> extractProblemDetail(res) ?: "No se pudo guardar el producto (HTTP ${res.code()})."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(tag, "Failed to update catalog item", e)
            return "Error de conexión al guardar el producto. Volvé a intentarlo."
        } finally {
            _isLoading.value = false
        }
    }

    fun normalizePriceString(price: String): String? = Companion.normalizePriceString(price)

    private fun extractProblemDetail(response: retrofit2.Response<*>): String? {
        return try {
            val raw = response.errorBody()?.string()
            if (raw.isNullOrBlank()) return null
            val json = JSONObject(raw)
            json.optString("detail").takeIf { it.isNotBlank() }
                ?: json.optString("title").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun checkoutProblem(response: retrofit2.Response<*>, fallback: String): String? {
        val detail = extractProblemDetail(response) ?: return fallback
        if (detail != "Catalog resource is unavailable." &&
            detail != "Cart catalog resource is unavailable." &&
            !(detail.startsWith("Product ") && detail.endsWith(" is unavailable."))
        ) return detail

        if (loadCatalog()) {
            val cartItemIds = _cart.value.map { it.item.id }.toSet()
            val draft = _items.value.firstOrNull { it.id in cartItemIds && it.status == "draft" }
            if (draft != null) {
                _pendingDraft.value = draft
                return null
            }
        }
        return "Hay productos del carrito que ya no están disponibles. Revisá el pedido o pedí ayuda al personal."
    }

    companion object {
        private val GROUPED_PRICE = Regex("""\d{1,3}(\.\d{3})+(,\d{1,2})?""")
        private val MONEY_REGEX = Regex("""\d{1,10}([.,]\d{1,2})?""")

        fun normalizePriceString(price: String): String? {
            val trimmed = price.trim().removePrefix("$").trim()
            val clean = if (GROUPED_PRICE.matches(trimmed)) trimmed.replace(".", "") else trimmed
            if (!MONEY_REGEX.matches(clean)) return null
            val amount = clean.replace(',', '.').toBigDecimal()
            return amount.takeIf { it.signum() > 0 }?.setScale(2)?.toPlainString()
        }
    }

    suspend fun quickCreateItem(
        name: String,
        price: String,
        categoryId: String,
        barcode: String?,
        itemType: String = "unit",
        isGeneric: Boolean = false,
        genericIcon: String? = null,
        trackStock: Boolean = false,
        stockQuantity: Int = 0,
        addToCart: Boolean = !isStaffSessionActive(),
        promptToPublish: Boolean = false
    ): Boolean {
        _isLoading.value = true
        touchStaffActivity()
        try {
            val formattedPrice = normalizePriceString(price)
            if (formattedPrice == null) {
                _statusMessage.value = "Precio inválido. Ingrese un valor numérico válido."
                return false
            }
            val cleanName = name.trim()
            if (cleanName.isBlank()) {
                _statusMessage.value = "El nombre del producto es obligatorio."
                return false
            }
            val cleanCategoryId = categoryId.trim()
            if (cleanCategoryId.isBlank()) {
                _statusMessage.value = "La categoría es obligatoria."
                return false
            }
            val normalizedBarcode = barcode?.trim()?.ifBlank { null }?.let { rawCode ->
                if (itemType == "weighted") {
                    ScaleBarcodeParser.normalizePlu(rawCode).ifBlank { null }
                } else {
                    rawCode
                }
            }
            if (itemType == "weighted" && normalizedBarcode.isNullOrBlank()) {
                _statusMessage.value = "El Código PLU numérico (1 a 5 dígitos, distinto de 00000) es obligatorio para productos de balanza."
                return false
            }
            if (itemType == "unit" && ScaleBarcodeParser.isScalePrefix(normalizedBarcode.orEmpty(), tenantPreset)) {
                _statusMessage.value = "Revisá la etiqueta de balanza y su PLU."
                return false
            }
            val request = CreateCatalogItemRequest(
                categoryId = cleanCategoryId,
                name = cleanName,
                price = formattedPrice,
                itemType = itemType,
                barcode = normalizedBarcode,
                isGeneric = if (itemType == "weighted") false else isGeneric,
                genericIcon = if (itemType == "weighted") null else genericIcon,
                trackStock = if (itemType == "weighted") false else trackStock,
                stockQuantity = if (itemType == "weighted") 0 else stockQuantity,
                status = "draft"
            )

            val res = api.createCatalogItem(tenantId, request)
            if (res.isSuccessful && res.body() != null) {
                val created = res.body()!!
                saveCatalogItem(created)
                if (promptToPublish && created.status == "draft") {
                    _pendingDraft.value = created
                    _statusMessage.value = null
                } else {
                    _statusMessage.value = "¡Producto \"${created.name}\" guardado como borrador! Publicalo desde Backoffice > Productos."
                }
                _pendingLookup.value = null
                return true
            } else {
                _statusMessage.value = "No se pudo crear el producto."
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to create catalog item", e)
            _statusMessage.value = "Error de red al crear el producto."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    private var failedStaffAuthAttempts = 0
    private var staffLockoutUntilMillis = 0L

    val isStaffLockedOut: Boolean
        get() = System.currentTimeMillis() < staffLockoutUntilMillis

    val remainingLockoutSeconds: Int
        get() = ((staffLockoutUntilMillis - System.currentTimeMillis()) / 1000).coerceAtLeast(0).toInt()

    fun resetStaffLockoutForTesting() {
        failedStaffAuthAttempts = 0
        staffLockoutUntilMillis = 0L
    }

    suspend fun verifyStaffCredentials(email: String, password: String): Boolean {
        if (isStaffLockedOut) {
            _statusMessage.value = "Acceso bloqueado por seguridad. Intente en $remainingLockoutSeconds s."
            return false
        }
        _isLoading.value = true
        try {
            val res = api.verifyStaff(tenantId, VerifyStaffRequest(email = email.trim(), password = password))
            if (res.isSuccessful && res.body()?.authorized == true) {
                failedStaffAuthAttempts = 0
                val body = res.body()!!
                startStaffSession(
                    userId = body.userId ?: "staff",
                    role = body.role ?: "employee",
                    email = email.trim()
                )
                return true
            } else {
                failedStaffAuthAttempts++
                if (failedStaffAuthAttempts >= 3) {
                    staffLockoutUntilMillis = System.currentTimeMillis() + (5 * 60 * 1000L) // 5 minutes
                    _statusMessage.value = "3 intentos fallidos. Acceso bloqueado por 5 minutos."
                } else {
                    val remaining = 3 - failedStaffAuthAttempts
                    _statusMessage.value = "Credenciales incorrectas o usuario no asignado a este local. ($remaining intentos restantes)"
                }
            }
        } catch (e: Exception) {
            Log.e(tag, "Staff verification error", e)
            _statusMessage.value = "Error de conexión al verificar credenciales."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    suspend fun checkout(
        paymentMethod: String, // "cash", "qr" (card deferred)
        customerName: String = "Cliente Autoservicio",
        discountCode: String? = null
    ): Boolean {
        if (_cart.value.isEmpty()) return false
        _isLoading.value = true
        val itemsList = _cart.value.map { line ->
            val key = if (line.isWeighted) "${line.item.id}@${line.calculatedSubtotalFormatted}" else line.item.id
            key to line.quantity
        }
        val cartHash = CheckoutAttemptStore.computeCartHash(itemsList, paymentMethod, customerName)
        val attempt = attemptStore?.getOrStartAttempt(tenantId, cartHash)
        val idempotencyKey = attempt?.idempotencyKey ?: UUID.randomUUID().toString()

        try {
            val request = CreateDirectOrderRequest(
                items = _cart.value.map { line ->
                    DirectOrderItemRequest(
                        kind = "item",
                        resourceId = line.item.id,
                        itemType = if (line.isWeighted) "weighted" else "unit",
                        quantity = if (line.isWeighted) 1 else line.quantity,
                        calculatedSubtotal = line.calculatedSubtotalFormatted
                    )
                },
                customer = DirectOrderCustomerRequest(name = customerName),
                notes = if (paymentMethod == "cash") "Pago en efectivo en mostrador" else null,
                tender = if (paymentMethod == "cash") "cash" else null,
                paymentStatus = if (paymentMethod == "cash") "pending" else null,
                discountCode = discountCode?.trim()?.ifBlank { null }
            )

            val res = api.createDirectOrder(tenantId, idempotencyKey, request)
            if (res.isSuccessful && res.body() != null) {
                val order = res.body()!!
                attempt?.let {
                    attemptStore?.markAttemptConfirmed(tenantId, it, order.id)
                    attemptStore?.clearConfirmedAttempt(tenantId)
                }

                val purchaseNum = order.purchaseNumber.toString()

                if (paymentMethod == "cash") {
                    val ticketPayload = TicketPayload(
                        orderId = order.id,
                        purchaseNumber = purchaseNum,
                        tenant = tenantName,
                        items = _cart.value.map { line ->
                            TicketItem(
                                id = line.item.id,
                                name = line.item.name,
                                quantity = line.quantity,
                                unitPrice = if (line.isWeighted) line.lineTotal else (line.item.price.toDoubleOrNull() ?: 0.0),
                                lineTotal = line.lineTotal,
                                itemType = if (line.isWeighted) "weighted" else "unit"
                            )
                        },
                        summary = TicketSummary(
                            subtotal = totalAmount,
                            total = order.total.toDoubleOrNull() ?: totalAmount
                        )
                    )
                    printerRouter?.printEspressoCashTicket(ticketPayload)
                }

                _cart.value = emptyList()
                _discountPreview.value = null
                _statusMessage.value = if (paymentMethod == "cash") {
                    "¡Pedido #$purchaseNum creado! Acercate a caja a abonar en efectivo."
                } else {
                    "¡Cobro confirmado! Ticket #$purchaseNum"
                }
                return true
            } else {
                attempt?.let { attemptStore?.markAttemptUnknown(tenantId, it) }
                _statusMessage.value = checkoutProblem(res, "Error al procesar el pedido.")
            }
        } catch (e: Exception) {
            Log.e(tag, "Checkout failed", e)
            attempt?.let { attemptStore?.markAttemptUnknown(tenantId, it) }
            _statusMessage.value = "Error de red al procesar el pedido."
        } finally {
            _isLoading.value = false
        }
        return false
    }

    suspend fun applyDiscountCode(code: String, tender: String? = null): Boolean {
        val clean = code.trim().uppercase(Locale.US)
        if (clean.isBlank() || _cart.value.isEmpty()) return false

        _isDiscountPreviewLoading.value = true
        _discountError.value = null
        try {
            val request = KioskDiscountPreviewRequest(
                items = _cart.value.map { line ->
                    KioskPaymentItemRequest(
                        catalogItemId = line.item.id,
                        quantity = if (line.isWeighted) 1 else line.quantity,
                        calculatedSubtotal = line.calculatedSubtotalFormatted
                    )
                },
                discountCode = clean,
                tender = tender
            )
            val res = api.previewKioskDiscount(tenantId, request)
            val body = res.body()
            if (res.isSuccessful && body != null) {
                if (body.eligible) {
                    _discountPreview.value = body
                    return true
                }
                _discountPreview.value = null
                _discountError.value = discountReasonMessage(body.reason)
            } else {
                _discountPreview.value = null
                _discountError.value = checkoutProblem(res, "No se pudo validar el código.")
            }
        } catch (e: Exception) {
            Log.e(tag, "Failed to preview discount", e)
            _discountPreview.value = null
            _discountError.value = "Error de conexión al validar el código."
        } finally {
            _isDiscountPreviewLoading.value = false
        }
        return false
    }

    fun clearDiscountPreview() {
        _discountPreview.value = null
        _discountError.value = null
    }

    fun clearDiscountError() {
        _discountError.value = null
    }

    private fun discountReasonMessage(reason: String?): String {
        return when (reason) {
            "DISCOUNT_NOT_FOUND" -> "Código de descuento inexistente."
            "DISCOUNT_INACTIVE" -> "El cupón está pausado."
            "DISCOUNT_SCHEDULED" -> "El cupón todavía no está vigente."
            "DISCOUNT_EXPIRED" -> "El cupón está vencido."
            "DISCOUNT_LIMIT_REACHED" -> "El cupón alcanzó su límite de canjes."
            "MIN_ORDER_NOT_MET" -> "El pedido no alcanza la compra mínima del cupón."
            "NO_QUALIFYING_ITEMS" -> "El cupón no aplica a los productos del pedido."
            "COUPON_TENDER_MISMATCH" -> "El cupón es exclusivo para pagos en efectivo."
            else -> "El código de descuento no es aplicable."
        }
    }

    suspend fun startQrPayment(
        customerName: String = "Cliente Autoservicio",
        discountCode: String? = null
    ): KioskPaymentSessionResponse? {
        if (_cart.value.isEmpty() || startingQr || _activeQrSession.value != null) return null
        startingQr = true
        _isLoading.value = true
        val itemsList = _cart.value.map { line ->
            val key = if (line.isWeighted) "${line.item.id}@${line.calculatedSubtotalFormatted}" else line.item.id
            key to line.quantity
        }
        val coupon = discountCode?.trim()?.takeIf { it.isNotEmpty() }
        val cartHash = CheckoutAttemptStore.computeCartHash(itemsList, coupon?.let { "qr:$it" } ?: "qr", customerName)
        val attempt = attemptStore?.getOrStartAttempt(tenantId, cartHash)
            ?: qrAttempt?.takeIf { it.cartHash == cartHash }
            ?: CheckoutAttempt(UUID.randomUUID().toString(), cartHash, AttemptStatus.PENDING)
        qrAttempt = attempt
        _qrNotice.value = null

        try {
            val request = KioskPaymentSessionRequest(
                items = _cart.value.map { line ->
                    KioskPaymentItemRequest(
                        catalogItemId = line.item.id,
                        quantity = if (line.isWeighted) 1 else line.quantity,
                        calculatedSubtotal = line.calculatedSubtotalFormatted
                    )
                },
                customer = KioskPaymentCustomerRequest(name = customerName),
                discountCode = discountCode?.trim()?.ifBlank { null }
            )

            val session = attempt.qrSession ?: run {
                val res = api.createKioskPaymentSession(tenantId, attempt.idempotencyKey, request)
                val created = res.body()
                if (!res.isSuccessful || created == null) {
                    val fallback = if (res.code() == 422) "Mercado Pago no está configurado en este local."
                        else "Error al iniciar sesión de pago con QR."
                    _statusMessage.value = checkoutProblem(res, fallback)
                    return null
                }
                attemptStore?.rememberQrSession(tenantId, attempt, created)
                qrAttempt = attempt.copy(qrSession = created)
                created
            }
            val status = pollPaymentStatus(session.paymentAttemptId)
            if (status == null) {
                _statusMessage.value = "No pudimos verificar el pago. Volvé a intentar para consultar el mismo QR."
                return null
            }
            if (handleQrStatus(session.paymentAttemptId, status)) return null
            if (status.status != "pending") {
                _statusMessage.value = "Estado de pago desconocido. Volvé a consultar el intento."
                return null
            }
            val remaining = status.secondsRemaining ?: runCatching {
                val expiresAt = java.time.Instant.parse(session.expiresAt).toEpochMilli()
                ((expiresAt - System.currentTimeMillis() + 999) / 1000).toInt()
            }.getOrDefault(0)
            val pending = session.copy(timeoutSeconds = remaining.coerceIn(0, session.timeoutSeconds.coerceAtLeast(0)))
            _activeQrSession.value = pending
            return pending
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(tag, "Start QR payment failed", e)
            _statusMessage.value = "Error de red al conectar con Mercado Pago."
        } finally {
            startingQr = false
            _isLoading.value = false
        }
        return null
    }

    suspend fun cancelQrPayment(attemptId: String) {
        if (_activeQrSession.value?.paymentAttemptId != attemptId || cancellingQr) return
        cancellingQr = true
        try {
            val response = api.cancelKioskPaymentAttempt(tenantId, attemptId, UUID.randomUUID().toString())
            // The cancel endpoint can also acknowledge an attempt that was already approved.
            val status = pollPaymentStatus(attemptId)
            if (qrAttempt?.qrSession?.paymentAttemptId != attemptId) return
            if (status != null && handleQrStatus(attemptId, status)) return
            _qrNotice.value = if (response.isSuccessful) "Verificando la cancelación del pago…"
                else "No se confirmó la cancelación. Volvé a intentar."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _qrNotice.value = "No se confirmó la cancelación. Seguimos consultando el mismo pago."
        } finally {
            cancellingQr = false
        }
    }

    suspend fun pollPaymentStatus(attemptId: String): KioskPaymentStatusResponse? {
        try {
            val res = api.getKioskPaymentStatus(tenantId, attemptId)
            if (res.isSuccessful && res.body() != null) {
                return res.body()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(tag, "Polling payment status failed", e)
        }
        return null
    }

    fun handleQrStatus(attemptId: String, status: KioskPaymentStatusResponse): Boolean {
        val attempt = qrAttempt ?: return true
        if (attempt.qrSession?.paymentAttemptId != attemptId) return true
        val message = when (status.status) {
            "approved" -> null
            "expired" -> "El QR venció. Podés volver a pagar con QR desde el carrito."
            "cancelled" -> "Pago cancelado. Podés volver a pagar con QR desde el carrito."
            "failed" -> if (status.reason == "cancelled_by_kiosk_timeout_or_user")
                "Pago cancelado. Podés volver a pagar con QR desde el carrito."
                else "El pago no se completó. Podés volver a pagar con QR desde el carrito."
            else -> return false
        }
        attemptStore?.finishQrAttempt(tenantId, attempt.idempotencyKey)
        qrAttempt = null
        _activeQrSession.value = null
        _qrNotice.value = null
        if (message == null) onPaymentApproved(status) else _statusMessage.value = message
        return true
    }

    private fun onPaymentApproved(statusResponse: KioskPaymentStatusResponse) {
        val itemsSnapshot = _cart.value.map { line ->
            TicketItem(
                id = line.item.id,
                name = line.item.name,
                quantity = line.quantity,
                unitPrice = if (line.isWeighted) line.lineTotal else (line.item.price.toDoubleOrNull() ?: 0.0),
                lineTotal = line.lineTotal,
                itemType = if (line.isWeighted) "weighted" else "unit"
            )
        }
        val currentTotal = statusResponse.total?.toDoubleOrNull() ?: totalAmount
        val purchaseNum = statusResponse.purchaseNumber ?: ""

        val payload = TicketPayload(
            orderId = statusResponse.orderId ?: UUID.randomUUID().toString(),
            purchaseNumber = purchaseNum,
            tenant = tenantName,
            items = itemsSnapshot,
            summary = TicketSummary(
                subtotal = currentTotal,
                total = currentTotal
            )
        )

        _activeQrSession.value = null
        _cart.value = emptyList()
        _discountPreview.value = null
        _approvedPayment.value = statusResponse
        _statusMessage.value = "¡Cobro confirmado! Ticket #$purchaseNum"

        printerRouter?.let { router ->
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    router.printKioskQrApprovedTicket(payload, statusResponse.paymentId)
                } catch (e: Exception) {
                    Log.e(tag, "Failed to print approved QR ticket", e)
                }
            }
        }
    }

    fun dismissApprovedPayment() {
        _approvedPayment.value = null
    }

}
