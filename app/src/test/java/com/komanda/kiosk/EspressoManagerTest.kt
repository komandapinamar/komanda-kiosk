package com.komanda.kiosk

import com.komanda.kiosk.core.network.BarcodeLookupResponseDto
import com.komanda.kiosk.core.network.BarcodeSuggestionDto
import com.komanda.kiosk.core.network.DiscountPage
import com.komanda.kiosk.core.network.DiscountSummary
import com.komanda.kiosk.core.network.NewDiscount
import com.komanda.kiosk.core.network.CashShiftDto
import com.komanda.kiosk.core.network.CashShiftResponse
import com.komanda.kiosk.core.network.CatalogCategoryDto
import com.komanda.kiosk.core.network.CatalogItemDto
import com.komanda.kiosk.core.network.CatalogResponse
import com.komanda.kiosk.core.network.CloseCashShiftRequest
import com.komanda.kiosk.core.network.CreateCategoryRequest
import com.komanda.kiosk.core.network.CreateCatalogItemRequest
import com.komanda.kiosk.core.network.CreateDirectOrderRequest
import com.komanda.kiosk.core.network.DashboardAnalyticsDto
import com.komanda.kiosk.core.network.FinancialSummaryDto
import com.komanda.kiosk.core.network.KioskDiscountPreviewRequest
import com.komanda.kiosk.core.network.KioskDiscountPreviewResponse
import com.komanda.kiosk.core.network.KioskPaymentCancelResponse
import com.komanda.kiosk.core.network.KioskPaymentSessionRequest
import com.komanda.kiosk.core.network.KioskPaymentSessionResponse
import com.komanda.kiosk.core.network.KioskPaymentStatusResponse
import com.komanda.kiosk.core.network.KomandaApi
import com.komanda.kiosk.core.network.MobileContextResponse
import com.komanda.kiosk.core.network.MobileLoginRequest
import com.komanda.kiosk.core.network.MobileLoginResponse
import com.komanda.kiosk.core.network.OpenCashShiftRequest
import com.komanda.kiosk.core.network.OrderDto
import com.komanda.kiosk.core.network.UpdateCatalogCategoryRequest
import com.komanda.kiosk.core.network.UpdateCatalogItemRequest
import com.komanda.kiosk.core.network.VerifyStaffRequest
import com.komanda.kiosk.core.network.VerifyStaffResponse
import com.komanda.kiosk.ui.AnalyticsRangePreset
import com.komanda.kiosk.ui.BulkProductRow
import com.komanda.kiosk.ui.EspressoManager
import com.komanda.kiosk.ui.ScaleBarcodeParser
import com.komanda.kiosk.ui.productsForEditor
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

open class FakeEspressoApi : KomandaApi {
    override suspend fun listDiscounts(tenantId: String, offset: Int): Response<DiscountPage> = Response.success(DiscountPage(emptyList(), 0))
    override suspend fun createDiscount(tenantId: String, body: NewDiscount): Response<DiscountSummary> = error("Unexpected createDiscount")
    override suspend fun setDiscountEpc(tenantId: String, id: String, version: Int, body: Map<String, String>): Response<DiscountSummary> = error("Unexpected setDiscountEpc")
    val paymentSessionKeys = mutableListOf<String>()
    var lastDirectOrderRequest: CreateDirectOrderRequest? = null
    var lastCatalogItemRequest: CreateCatalogItemRequest? = null
    var lastCatalogItemPatch: UpdateCatalogItemRequest? = null
    var lastCreateCategoryRequest: CreateCategoryRequest? = null
    var mockCreateCategorySuccess: Boolean = true
    var mockCreateCatalogItemSuccess: Boolean = true
    val items = mutableListOf(
        CatalogItemDto(
            id = "item-1",
            name = "Coca-Cola 500ml",
            price = "1500.00",
            categoryId = "cat-1",
            barcode = "7790895000997",
            status = "active"
        ),
        CatalogItemDto(
            id = "item-2",
            name = "Café Espresso",
            price = "2000.00",
            categoryId = "cat-2",
            isGeneric = true,
            genericIcon = "Cafe",
            status = "active"
        )
    )

    override suspend fun mobileLogin(body: MobileLoginRequest): Response<MobileLoginResponse> =
        Response.success(MobileLoginResponse("token", "2026-09-15T00:00:00Z"))

    override suspend fun mobileRevokeSession(authHeader: String?): Response<Unit> =
        Response.success(Unit)

    override suspend fun getMobileContext(authHeader: String?): Response<MobileContextResponse> =
        Response.success(MobileContextResponse(emptyList()))

    var mockVerifyStaffSuccess: Boolean = true
    var mockVerifyStaffRole: String = "admin"

    override suspend fun verifyStaff(
        tenantId: String,
        body: VerifyStaffRequest
    ): Response<VerifyStaffResponse> {
        return if (mockVerifyStaffSuccess) {
            Response.success(VerifyStaffResponse(authorized = true, userId = "usr-1", role = mockVerifyStaffRole))
        } else {
            Response.error(401, okhttp3.ResponseBody.create(null, "{\"error\": \"INVALID_CREDENTIALS\"}"))
        }
    }

    override suspend fun createDirectOrder(
        tenantId: String,
        idempotencyKey: String,
        body: CreateDirectOrderRequest
    ): Response<OrderDto> {
        lastDirectOrderRequest = body
        val order = OrderDto(
            id = "order-101",
            tenantId = tenantId,
            locationId = "loc-1",
            purchaseNumber = "1042",
            fulfillmentStatus = "approved",
            paymentStatus = "paid",
            source = "espresso_kiosk",
            total = "3500.00",
            currency = "ARS"
        )
        return Response.success(order)
    }

    val categories = mutableListOf(
        CatalogCategoryDto(id = "cat-1", name = "Bebidas"),
        CatalogCategoryDto(id = "cat-2", name = "Cafetería")
    )

    override suspend fun listCategories(tenantId: String): Response<CatalogResponse<CatalogCategoryDto>> =
        Response.success(CatalogResponse(categories.toList()))

    override suspend fun createCategory(
        tenantId: String,
        body: CreateCategoryRequest
    ): Response<CatalogCategoryDto> {
        lastCreateCategoryRequest = body
        if (!mockCreateCategorySuccess) {
            return Response.error(422, okhttp3.ResponseBody.create(null, "{\"error\": \"CATEGORY_CREATION_FAILED\"}"))
        }
        val newCat = CatalogCategoryDto(
            id = "cat-${categories.size + 1}",
            name = body.name,
            description = body.description,
            status = body.status
        )
        categories.add(newCat)
        return Response.success(newCat)
    }

    override suspend fun listItems(tenantId: String): Response<CatalogResponse<CatalogItemDto>> =
        Response.success(CatalogResponse(items.toList()))

    override suspend fun lookupBarcode(tenantId: String, barcode: String): Response<BarcodeLookupResponseDto> {
        if (barcode == "001EPC") return Response.success(BarcodeLookupResponseDto("discount", discountCode = "PROMO10"))
        val existing = items.find { it.barcode == barcode }
        if (existing != null) {
            return Response.success(BarcodeLookupResponseDto(source = "tenant", item = existing))
        }
        if (barcode == "7791234567890") {
            return Response.success(
                BarcodeLookupResponseDto(
                    source = "global",
                    suggestion = BarcodeSuggestionDto(name = "Alfajor Havanna", suggestedCategory = "Snacks")
                )
            )
        }
        return Response.success(BarcodeLookupResponseDto(source = "none"))
    }

    override suspend fun createCatalogItem(
        tenantId: String,
        body: CreateCatalogItemRequest
    ): Response<CatalogItemDto> {
        lastCatalogItemRequest = body
        if (!mockCreateCatalogItemSuccess) {
            return Response.error(422, okhttp3.ResponseBody.create(null, "{\"error\": \"ITEM_CREATION_FAILED\"}"))
        }
        val newItem = CatalogItemDto(
            id = "item-${items.size + 1}",
            name = body.name,
            price = body.price,
            categoryId = body.categoryId,
            itemType = body.itemType,
            barcode = body.barcode,
            isGeneric = body.isGeneric,
            genericIcon = body.genericIcon,
            trackStock = body.trackStock,
            stockQuantity = body.stockQuantity,
            status = body.status
        )
        items.add(newItem)
        return Response.success(newItem)
    }

    override suspend fun updateCatalogItem(
        tenantId: String,
        itemId: String,
        ifMatch: String,
        body: UpdateCatalogItemRequest
    ): Response<CatalogItemDto> {
        val index = items.indexOfFirst { it.id == itemId }
        if (index < 0) {
            return Response.error(404, okhttp3.ResponseBody.create(null, "{}"))
        }
        val current = items[index]
        lastCatalogItemPatch = body
        if (ifMatch != current.version.toString() || body.version != current.version) {
            return Response.error(409, okhttp3.ResponseBody.create(null, "{}"))
        }
        val updated = current.copy(
            itemType = body.itemType ?: current.itemType,
            barcode = body.barcode ?: current.barcode,
            name = body.name ?: current.name,
            price = body.price ?: current.price,
            categoryId = body.categoryId ?: current.categoryId,
            status = body.status ?: current.status,
            version = current.version + 1
        )
        items[index] = updated
        return Response.success(updated)
    }

    override suspend fun updateCatalogCategory(
        tenantId: String,
        categoryId: String,
        ifMatch: String,
        body: UpdateCatalogCategoryRequest
    ): Response<CatalogCategoryDto> {
        val index = categories.indexOfFirst { it.id == categoryId }
        if (index < 0) {
            return Response.error(404, okhttp3.ResponseBody.create(null, "{}"))
        }
        val current = categories[index]
        val updated = current.copy(
            status = body.status ?: current.status,
            version = current.version + 1
        )
        categories[index] = updated
        return Response.success(updated)
    }

    var currentShift: CashShiftDto? = null

    override suspend fun getCurrentCashShift(tenantId: String): Response<CashShiftResponse> =
        Response.success(CashShiftResponse(currentShift))

    var analyticsResponse: DashboardAnalyticsDto = DashboardAnalyticsDto()
    var mockAnalyticsSuccess: Boolean = true

    override suspend fun getDashboardAnalytics(
        tenantId: String,
        from: String?,
        to: String?,
        granularity: String?,
        source: String?
    ): Response<DashboardAnalyticsDto> {
        return if (mockAnalyticsSuccess) {
            Response.success(analyticsResponse)
        } else {
            Response.error(403, okhttp3.ResponseBody.create(null, "{\"code\": \"FORBIDDEN_ROLE\"}"))
        }
    }

    override suspend fun openCashShift(
        tenantId: String,
        body: OpenCashShiftRequest
    ): Response<CashShiftDto> {
        val shift = CashShiftDto(
            id = "shift-1",
            tenantId = tenantId,
            openingBalance = body.openingBalance,
            status = "open",
            openedAt = "2026-09-15T08:00:00Z",
            notes = body.notes
        )
        currentShift = shift
        return Response.success(shift)
    }

    override suspend fun closeCashShift(
        tenantId: String,
        shiftId: String,
        body: CloseCashShiftRequest
    ): Response<CashShiftDto> {
        val shift = currentShift!!.copy(
            status = "closed",
            closingBalance = body.closingBalance,
            closedAt = "2026-09-15T20:00:00Z",
            notes = body.notes
        )
        currentShift = null
        return Response.success(shift)
    }

    var lastPaymentSessionRequest: KioskPaymentSessionRequest? = null
    var lastCancelledAttemptId: String? = null
    var lastDiscountPreviewRequest: KioskDiscountPreviewRequest? = null
    var mockDiscountEligible: Boolean = true
    var mockDiscountReason: String? = null

    override suspend fun previewKioskDiscount(
        tenantId: String,
        body: KioskDiscountPreviewRequest
    ): Response<KioskDiscountPreviewResponse> {
        lastDiscountPreviewRequest = body
        return Response.success(
            KioskDiscountPreviewResponse(
                eligible = mockDiscountEligible,
                reason = mockDiscountReason,
                code = body.discountCode,
                name = "Promo Test",
                subtotal = "3500.00",
                discountTotal = if (mockDiscountEligible) "350.00" else "0.00",
                total = if (mockDiscountEligible) "3150.00" else "3500.00",
                applicableTender = "all"
            )
        )
    }


    override suspend fun createKioskPaymentSession(
        tenantId: String,
        idempotencyKey: String,
        body: KioskPaymentSessionRequest
    ): Response<KioskPaymentSessionResponse> {
        lastPaymentSessionRequest = body
        paymentSessionKeys.add(idempotencyKey)
        return Response.success(
            KioskPaymentSessionResponse(
                paymentAttemptId = "att-123",
                cartId = "cart-123",
                total = "3500.00",
                currency = "ARS",
                qrData = "https://mercadopago.com/init_point_mock",
                expiresAt = "2026-09-23T16:02:00.000Z",
                timeoutSeconds = 120
            )
        )
    }

    override suspend fun cancelKioskPaymentAttempt(
        tenantId: String,
        attemptId: String,
        idempotencyKey: String
    ): Response<KioskPaymentCancelResponse> {
        lastCancelledAttemptId = attemptId
        return Response.success(
            KioskPaymentCancelResponse(
                status = "cancelled",
                cancelledAt = "2026-09-23T16:01:00.000Z"
            )
        )
    }

    var mockPaymentStatusResponse: KioskPaymentStatusResponse? = null

    override suspend fun getKioskPaymentStatus(
        tenantId: String,
        attemptId: String
    ): Response<KioskPaymentStatusResponse> {
        return Response.success(
            mockPaymentStatusResponse ?: KioskPaymentStatusResponse(
                status = "pending",
                secondsRemaining = 90
            )
        )
    }
}

class EspressoManagerTest {
    @Test
    fun scaleLabelOffersConversionOfExistingUnit() = runTest {
        val api = FakeEspressoApi()
        val unit = api.items.first().copy(barcode = "99954")
        api.items[0] = unit
        val manager = EspressoManager("tenant", "Local", api)
        manager.onBarcodeScanned("22999540200000")
        assertEquals(unit.id, manager.conversionItem.value?.id)
        assertNotNull(manager.confirmScaleConversion())
        assertNull(api.lastCatalogItemPatch)
        manager.dismissPendingLookup()
        assertNull(manager.conversionItem.value)
        manager.onBarcodeScanned("22999540200000")
        api.mockVerifyStaffRole = "owner"
        manager.verifyStaffCredentials("owner@example.com", "password")
        assertNull(manager.confirmScaleConversion())
        assertEquals("weighted", api.items.first().itemType)
        assertEquals(unit.id, manager.cart.value.single().item.id)
        assertEquals(2000.0, manager.cart.value.single().calculatedSubtotal)
        assertNull(api.lastCatalogItemRequest)
    }

    @Test
    fun expiredReplayNeverDisplaysOldQrAndNextCheckoutStartsFresh() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager("tenant", "Local", api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "expired")
        assertNull(manager.startQrPayment())
        assertNull(manager.activeQrSession.value)
        assertTrue(manager.statusMessage.value.orEmpty().contains("venció"))
        assertEquals(1, manager.cart.value.size)
        assertNull(api.lastCancelledAttemptId)
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "pending", secondsRemaining = 38)
        assertEquals(38, manager.startQrPayment()?.timeoutSeconds)
        assertEquals(2, api.paymentSessionKeys.distinct().size)
    }

    @Test
    fun uncertainStatusRetriesExistingQrWithoutCreatingAnotherPayment() = runTest {
        var offline = true
        val api = object : FakeEspressoApi() {
            override suspend fun getKioskPaymentStatus(tenantId: String, attemptId: String): Response<KioskPaymentStatusResponse> {
                if (offline) return Response.error(503, "".toResponseBody())
                return super.getKioskPaymentStatus(tenantId, attemptId)
            }
        }
        val manager = EspressoManager("tenant", "Local", api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")
        assertNull(manager.startQrPayment())
        offline = false
        assertNotNull(manager.startQrPayment())
        assertEquals(1, api.paymentSessionKeys.size)
        manager.cancelQrPayment("att-123")
        assertNotNull(manager.activeQrSession.value) // cancellation is unconfirmed while status is pending
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "approved", orderId = "order-1")
        manager.cancelQrPayment("att-123")
        assertEquals("order-1", manager.approvedPayment.value?.orderId)
        assertTrue(manager.cart.value.isEmpty())
    }
    @Test
    fun editsPausedProductAndMovesItWithoutChangingItsAvailability() = runTest {
        val api = FakeEspressoApi()
        val paused = api.items.first().copy(status = "unavailable", version = 3)
        api.items[0] = paused
        val manager = EspressoManager("tenant-1", "Tienda", api)
        manager.loadCatalog()
        assertTrue(manager.backofficeItems.value.contains(paused))
        assertTrue(manager.items.value.none { it.id == paused.id })

        assertNull(manager.editCatalogItem(paused, "Bebida fría", "1700,50", "cat-2"))
        val updated = manager.backofficeItems.value.first { it.id == paused.id }
        assertEquals("Bebida fría", updated.name)
        assertEquals("1700.50", updated.price)
        assertEquals("cat-2", updated.categoryId)
        assertEquals("unavailable", updated.status)
        assertEquals(4, updated.version)
        assertNull(api.lastCatalogItemPatch?.status)
        assertTrue(manager.items.value.none { it.id == paused.id })
    }

    @Test
    fun backofficeRefreshFindsNewUnitItemByCategoryNamePluAndScaleLabel() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager("tenant-1", "Local", api)
        manager.loadCatalog()
        val meat = api.items.first().copy(id = "cut", name = "Colita de cuadril", barcode = "54322")
        api.items.add(meat)
        assertTrue(productsForEditor(manager.backofficeItems.value, "cat-1", "cuadril").isEmpty())

        assertTrue(manager.loadCatalog())
        val items = manager.backofficeItems.value
        assertTrue(productsForEditor(items, "cat-1", "").contains(meat))
        assertFalse(productsForEditor(items, "cat-2", "").contains(meat))
        for (query in listOf(" CUADRIL ", "54322", "2254322700003", "22543224507500", "225432212345678")) {
            assertEquals(listOf(meat), productsForEditor(items, "cat-2", query))
        }
    }

    @Test
    fun editMeatFromUnitToWeightedAndCorrectPluWithoutDuplicatingProduct() = runTest {
        val api = FakeEspressoApi()
        val meat = api.items.first().copy(name = "Colita", price = "35000.00", barcode = "40007", version = 3)
        api.items[0] = meat
        val manager = EspressoManager("tenant-1", "Marisma", api)
        manager.loadCatalog()

        assertNull(manager.editCatalogItem(meat, meat.name, meat.price, "cat-1", "weighted", meat.barcode))
        assertEquals("weighted", api.lastCatalogItemPatch?.itemType)
        assertEquals("40007", api.lastCatalogItemPatch?.barcode)
        assertEquals(3, api.lastCatalogItemPatch?.version)
        assertNull(api.lastCatalogItemPatch?.price)

        val converted = manager.backofficeItems.value.single { it.id == meat.id }
        assertEquals(4, converted.version)
        assertNull(manager.editCatalogItem(converted, "Colita de cuadril", "35.500,50", "cat-1", barcode = "22543224507500"))
        val updated = manager.items.value.single { it.id == meat.id }
        assertEquals("Colita de cuadril", updated.name)
        assertEquals("35500.50", updated.price)
        assertEquals("54322", updated.barcode)
        assertEquals("weighted", updated.itemType)
        assertEquals(5, updated.version)
        manager.onBarcodeScanned("22543224507500")
        assertEquals(meat.id, manager.cart.value.single().item.id)
        assertEquals("45075.00", manager.cart.value.single().calculatedSubtotalFormatted)
        assertNull(api.lastCatalogItemRequest)
    }

    @Test
    fun publishingAndEditingPriceKeepWeightedTypeAndPlu() = runTest {
        val api = FakeEspressoApi()
        api.items[0] = api.items.first().copy(itemType = "weighted", barcode = "40007", status = "draft")
        val manager = EspressoManager("tenant-1", "Local", api)
        manager.loadCatalog()
        assertEquals(1, manager.publishDrafts().publishedItems)
        assertEquals("weighted", api.lastCatalogItemPatch?.itemType)
        val active = manager.items.value.first()
        assertNull(manager.editCatalogItem(active, active.name, "$ 35.000", "cat-1"))
        assertEquals("weighted", api.lastCatalogItemPatch?.itemType)
        assertNull(api.lastCatalogItemPatch?.barcode)
        assertEquals("35000.00", manager.items.value.first().price)
        assertEquals("40007", manager.items.value.first().barcode)
    }

    @Test
    fun editingPluRejectsInvalidOrDuplicateCodesAndPreservesLeadingZeros() = runTest {
        val api = FakeEspressoApi()
        val meat = api.items.first().copy(itemType = "weighted", barcode = "40007")
        api.items[0] = meat
        api.items[1] = api.items[1].copy(barcode = "00123")
        val manager = EspressoManager("tenant-1", "Local", api)
        manager.loadCatalog()
        for (badCode in listOf("", "00000", "123", "abc12", "123456", "2254322700004", "7790895000997")) {
            assertNotNull(manager.editCatalogItem(meat, meat.name, meat.price, "cat-1", barcode = badCode))
        }
        assertNull(api.lastCatalogItemPatch)
        assertNull(manager.editCatalogItem(meat, meat.name, meat.price, "cat-1", barcode = "72"))
        assertEquals("00072", api.lastCatalogItemPatch?.barcode)
    }

    @Test
    fun refusesMovingActiveProductToDraftCategory() = runTest {
        val api = FakeEspressoApi()
        api.categories.add(CatalogCategoryDto("cat-3", "Snacks", status = "draft"))
        val manager = EspressoManager("tenant-1", "Tienda", api)
        manager.loadCatalog()
        val item = manager.backofficeItems.value.first()

        assertNotNull(manager.editCatalogItem(item, item.name, item.price, "cat-3"))
        assertNull(api.lastCatalogItemPatch)
        assertEquals(item, manager.backofficeItems.value.first())
    }

    @Test
    fun refreshesCatalogWhenAnEditUsesAnOldVersion() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager("tenant-1", "Tienda", api)
        manager.loadCatalog()
        val item = manager.backofficeItems.value.first()
        api.items[0] = item.copy(name = "Editado en otro equipo", version = item.version + 1)

        assertNotNull(manager.editCatalogItem(item, "Otro nombre", item.price, item.categoryId.orEmpty()))
        assertEquals("Editado en otro equipo", manager.backofficeItems.value.first().name)
    }


    @Test
    fun loadCatalog_populatesCategoriesAndItems() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        manager.loadCatalog()

        assertEquals(2, manager.categories.value.size)
        assertEquals(2, manager.items.value.size)
    }

    @Test
    fun onBarcodeScanned_whenItemExistsLocally_addsDirectlyToCart() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("7790895000997")

        assertEquals(1, manager.cart.value.size)
        assertEquals("Coca-Cola 500ml", manager.cart.value[0].item.name)
        assertEquals(1, manager.cart.value[0].quantity)
        assertEquals(1500.0, manager.totalAmount, 0.01)
    }

    @Test
    fun onBarcodeScanned_whenItemScannedTwice_incrementsQuantity() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("7790895000997")
        manager.onBarcodeScanned("7790895000997")

        assertEquals(1, manager.cart.value.size)
        assertEquals(2, manager.cart.value[0].quantity)
        assertEquals(3000.0, manager.totalAmount, 0.01)
    }

    @Test
    fun onBarcodeScanned_whenBarcodeUnknown_triggersQuickAddSuggestion() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("7791234567890")

        assertEquals(0, manager.cart.value.size)
        assertNotNull(manager.pendingLookup.value)
        assertEquals("7791234567890", manager.pendingLookup.value?.first)
        assertEquals("Alfajor Havanna", manager.pendingLookup.value?.second?.name)
    }

    @Test
    fun quickCreateItem_persistsAsDraftWithoutCart() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val success = manager.quickCreateItem(
            name = "Galletitas Oreo",
            price = "1200.00",
            categoryId = "cat-1",
            barcode = "7799999999999",
            isGeneric = false,
            genericIcon = null,
            trackStock = true,
            stockQuantity = 50
        )

        assertTrue(success)
        assertEquals(0, manager.cart.value.size)
        val created = manager.items.value.first { it.name == "Galletitas Oreo" }
        assertEquals("draft", created.status)
    }

    @Test
    fun staffSession_whenActive_quickCreateItemDoesNotPolluteCart() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.startStaffSession(userId = "usr-1", role = "admin", email = "admin@kiosk.com")
        assertTrue(manager.isStaffSessionActive())
        assertNotNull(manager.activeStaffSession.value)

        val success = manager.quickCreateItem(
            name = "Alfajor Havanna 70% Cacao",
            price = "2500.00",
            categoryId = "cat-1",
            barcode = "7791234567890",
            trackStock = true,
            stockQuantity = 24
        )

        assertTrue(success)
        // Cart MUST remain empty in batch stocking mode!
        assertEquals(0, manager.cart.value.size)
        // Product MUST be present in catalog!
        assertEquals(1, manager.items.value.filter { it.name == "Alfajor Havanna 70% Cacao" }.size)
    }

    @Test
    fun createCategory_persistsAndAppendsToCategories() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        val initialSize = manager.categories.value.size

        val newCat = manager.createCategory("Bazar y Regalería")

        assertNotNull(newCat)
        assertEquals("Bazar y Regalería", newCat?.name)
        assertEquals(initialSize + 1, manager.categories.value.size)
        assertTrue(manager.categories.value.any { it.name == "Bazar y Regalería" })
    }

    @Test
    fun endStaffSession_clearsSessionAndLeavesCartIntact() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        manager.startStaffSession(userId = "usr-1", role = "admin", email = "admin@kiosk.com")
        assertTrue(manager.isStaffSessionActive())

        manager.endStaffSession()
        org.junit.Assert.assertFalse(manager.isStaffSessionActive())
        assertNull(manager.activeStaffSession.value)
    }

    @Test
    fun genericItemSelection_addsToCart() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val genericItem = manager.items.value.find { it.isGeneric }!!
        manager.addToCart(genericItem)

        assertEquals(1, manager.cart.value.size)
        assertEquals("Café Espresso", manager.cart.value[0].item.name)
        assertEquals(2000.0, manager.totalAmount, 0.01)
    }

    @Test
    fun checkout_clearsCartAndCallsApi() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")

        val success = manager.checkout(paymentMethod = "cash")

        assertTrue(success)
        assertEquals(0, manager.cart.value.size)
        assertEquals("Pago en efectivo en mostrador", api.lastDirectOrderRequest?.notes)
        assertEquals("cash", api.lastDirectOrderRequest?.tender)
        assertEquals("pending", api.lastDirectOrderRequest?.paymentStatus)
        assertTrue(manager.statusMessage.value?.contains("Acercate a caja a abonar en efectivo") == true)
    }

    @Test
    fun checkout_qrPaymentMethod_clearsCartAndCallsApi() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")

        val success = manager.checkout(paymentMethod = "qr")

        assertTrue(success)
        assertEquals(0, manager.cart.value.size)
        assertNull(api.lastDirectOrderRequest?.notes)
        assertNull(api.lastDirectOrderRequest?.tender)
        assertNull(api.lastDirectOrderRequest?.paymentStatus)
        assertTrue(manager.statusMessage.value?.contains("¡Cobro confirmado!") == true)
    }

    @Test
    fun startQrPayment_createsSessionAndUpdatesActiveQrSession() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")

        val session = manager.startQrPayment()

        assertNotNull(session)
        assertEquals("att-123", session?.paymentAttemptId)
        assertEquals(90, session?.timeoutSeconds)
        assertEquals(session, manager.activeQrSession.value)
        assertEquals(1, api.lastPaymentSessionRequest?.items?.size)
        // Cart must remain intact while QR is displaying
        assertEquals(1, manager.cart.value.size)
    }

    @Test
    fun cancelQrPayment_callsApiAndClearsActiveQrSessionPreservingCart() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")

        manager.startQrPayment()
        assertNotNull(manager.activeQrSession.value)

        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "failed", reason = "cancelled_by_kiosk_timeout_or_user")
        manager.cancelQrPayment("att-123")

        assertEquals("att-123", api.lastCancelledAttemptId)
        assertNull(manager.activeQrSession.value)
        // Cart must be preserved after cancellation
        assertEquals(1, manager.cart.value.size)
        assertTrue(manager.statusMessage.value?.contains("cancelado") == true)
    }

    @Test
    fun pollPaymentStatus_returnsCurrentStatus() = runTest {
        val api = FakeEspressoApi()
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(
            status = "pending",
            secondsRemaining = 80
        )
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        val status = manager.pollPaymentStatus("att-123")

        assertNotNull(status)
        assertEquals("pending", status?.status)
        assertEquals(80, status?.secondsRemaining)
    }

    @Test
    fun onPaymentApproved_clearsCartAndQrSessionSetsApprovedPayment() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7790895000997")
        manager.startQrPayment()

        val approvedStatus = KioskPaymentStatusResponse(
            status = "approved",
            orderId = "ord-1",
            purchaseNumber = "1042",
            total = "1500.00",
            paymentId = "mp-99"
        )

        manager.handleQrStatus("att-123", approvedStatus)

        assertEquals(0, manager.cart.value.size)
        assertNull(manager.activeQrSession.value)
        assertEquals("approved", manager.approvedPayment.value?.status)
        assertEquals("1042", manager.approvedPayment.value?.purchaseNumber)
        assertTrue(manager.statusMessage.value?.contains("Ticket #1042") == true)

        manager.dismissApprovedPayment()
        assertNull(manager.approvedPayment.value)
    }

    @Test
    fun cashShift_openAndCloseLifecycle() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        // Initial check: no open shift
        manager.loadCashShift()
        assertNull(manager.activeShift.value)

        // Open shift with 5000 opening balance
        val opened = manager.openCashShift(amount = "5000.00", notes = "Apertura mañana")
        assertTrue(opened)
        assertEquals("open", manager.activeShift.value?.status)
        assertEquals("5000.00", manager.activeShift.value?.openingBalance)

        // Close shift
        val closed = manager.closeCashShift(closingBalance = "12500.00", notes = "Cierre noche")
        assertTrue(closed)
        assertNull(manager.activeShift.value)
    }

    @Test
    fun normalizePriceString_formatsIntegersAndDecimalsWithTwoDecimalPlaces() {
        assertEquals("2500.00", EspressoManager.normalizePriceString("2500"))
        assertEquals("2500.50", EspressoManager.normalizePriceString("2500.5"))
        assertEquals("2500.50", EspressoManager.normalizePriceString("2500,5"))
        assertEquals("1500.50", EspressoManager.normalizePriceString("1500,50"))
        assertEquals("2500.50", EspressoManager.normalizePriceString("$ 2500,50"))
        assertEquals("3500.00", EspressoManager.normalizePriceString(" 3500 "))
        assertEquals("1250.50", EspressoManager.normalizePriceString("1.250,50"))
        assertEquals("40000.00", EspressoManager.normalizePriceString("40.000"))
        assertEquals("1234567.50", EspressoManager.normalizePriceString("$ 1.234.567,50"))
    }

    @Test
    fun normalizePriceString_rejectsInvalidOrNegativeInputs() {
        assertNull(EspressoManager.normalizePriceString("0"))
        assertNull(EspressoManager.normalizePriceString("-10"))
        assertNull(EspressoManager.normalizePriceString("abc"))
        assertNull(EspressoManager.normalizePriceString("1.2.3,50"))
        assertNull(EspressoManager.normalizePriceString("1e3"))
        assertNull(EspressoManager.normalizePriceString("40,000"))
        assertNull(EspressoManager.normalizePriceString(""))
        assertNull(EspressoManager.normalizePriceString("   "))
    }

    @Test
    fun createCategory_createsDraft() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val newCat = manager.createCategory("Snacks y Golosinas")

        assertNotNull(newCat)
        assertEquals("draft", api.lastCreateCategoryRequest?.status)
        assertEquals("Snacks y Golosinas", api.lastCreateCategoryRequest?.name)
    }

    @Test
    fun quickCreateItem_withCommaPrice_normalizesPriceInRequest() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val success = manager.quickCreateItem(
            name = "Alfajor Marplatense",
            price = "2500,5",
            categoryId = "cat-1",
            barcode = "7791234567890",
            trackStock = true,
            stockQuantity = 20
        )

        assertTrue(success)
        assertEquals("2500.50", api.lastCatalogItemRequest?.price)
        val createdInCatalog = manager.items.value.find { it.barcode == "7791234567890" }
        assertNotNull(createdInCatalog)
        assertEquals("2500.50", createdInCatalog?.price)
    }

    @Test
    fun quickCreateItem_withInvalidPrice_failsAndDoesNotCallApi() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val success = manager.quickCreateItem(
            name = "Alfajor Inválido",
            price = "gratis",
            categoryId = "cat-1",
            barcode = "7791234567890"
        )

        org.junit.Assert.assertFalse(success)
        assertNull(api.lastCatalogItemRequest)
        assertTrue(manager.statusMessage.value?.contains("Precio inválido") == true)
    }

    @Test
    fun scannedDraft_requiresOwnerConfirmationBeforeItCanBeSold() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        // 1. Initial scan: unknown barcode triggers pendingLookup
        manager.onBarcodeScanned("7798888888888")
        assertNotNull(manager.pendingLookup.value)
        assertEquals("7798888888888", manager.pendingLookup.value?.first)
        assertEquals(0, manager.cart.value.size)

        val category = requireNotNull(manager.createCategory("Golosinas"))
        val otherDraft = api.items.first().copy(id = "unrelated", barcode = "7797777777777", status = "draft")
        api.items.add(otherDraft)

        // 2. Quick create prompts for publication but leaves the product in draft.
        val success = manager.quickCreateItem(
            name = "Chicle Menta",
            price = "500",
            categoryId = category.id,
            barcode = "7798888888888",
            addToCart = false,
            promptToPublish = true
        )
        assertTrue(success)
        assertNull(manager.pendingLookup.value)
        assertEquals("Chicle Menta", manager.pendingDraft.value?.name)
        manager.dismissPendingDraft()

        // 3. Rescanning reopens the prompt without adding it to the cart.
        manager.onBarcodeScanned("7798888888888")
        assertTrue(manager.cart.value.isEmpty())
        assertNull(manager.pendingLookup.value)
        assertNull(manager.lastScannedProduct.value)
        val draft = requireNotNull(manager.pendingDraft.value)
        assertEquals("Chicle Menta", draft.name)
        assertNotNull(manager.publishPendingDraft())
        manager.startStaffSession("employee", "employee", "employee@example.com")
        assertNotNull(manager.publishPendingDraft())
        assertEquals("draft", api.items.first { it.id == draft.id }.status)

        // 4. The owner publishes this product and its category, then it can be scanned.
        api.mockVerifyStaffRole = "owner"
        assertTrue(manager.verifyStaffCredentials("owner@example.com", "password"))
        assertEquals("draft", api.items.first { it.id == draft.id }.status)
        assertNull(manager.publishPendingDraft())
        assertNull(manager.pendingDraft.value)
        assertEquals("active", api.categories.first { it.id == category.id }.status)
        assertEquals("active", api.items.first { it.id == draft.id }.status)
        assertEquals("draft", api.items.first { it.id == otherDraft.id }.status)
        manager.onBarcodeScanned("7798888888888")
        assertEquals(1, manager.cart.value.size)
        assertEquals("Chicle Menta", manager.cart.value[0].item.name)
        assertEquals(500.0, manager.totalAmount, 0.01)
        assertNull(manager.pendingLookup.value)
    }

    @Test
    fun quickCreateItem_whenApiReturnsError_returnsFalseAndPreservesPendingLookup() = runTest {
        val api = FakeEspressoApi()
        api.mockCreateCatalogItemSuccess = false
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.onBarcodeScanned("7791234567890")
        assertNotNull(manager.pendingLookup.value)

        val success = manager.quickCreateItem(
            name = "Alfajor Havanna",
            price = "2500.00",
            categoryId = "cat-1",
            barcode = "7791234567890"
        )

        org.junit.Assert.assertFalse(success)
        assertNotNull(manager.pendingLookup.value)
        assertEquals("No se pudo crear el producto.", manager.statusMessage.value)
    }

    @Test
    fun createCategory_whenApiReturnsError_returnsNullAndSetsErrorMessage() = runTest {
        val api = FakeEspressoApi()
        api.mockCreateCategorySuccess = false
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        val cat = manager.createCategory("Golosinas")

        assertNull(cat)
        assertEquals("Error al crear la categoría.", manager.statusMessage.value)
    }

    @Test
    fun scanningSameProductTwice_updatesFeedbackAndQuantity() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("7790895000997")
        assertNotNull(manager.lastScannedProduct.value)
        assertEquals(1, manager.lastScannedProduct.value?.quantityInCart)

        manager.onBarcodeScanned("7790895000997")
        assertEquals(1, manager.cart.value.size)
        assertEquals(2, manager.cart.value[0].quantity)
        assertEquals(2, manager.lastScannedProduct.value?.quantityInCart)
        assertEquals("Coca-Cola 500ml", manager.lastScannedProduct.value?.productName)
    }

    @Test
    fun bulkCreateItems_createsValidRowsAndReportsInvalidOnes() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        val result = manager.bulkCreateItems(
            rows = listOf(
                BulkProductRow(name = "Agua 500ml", price = "1200"),
                BulkProductRow(name = "", price = "900"),
                BulkProductRow(name = "Jugo", price = "-5")
            ),
            categoryId = "cat-1"
        )

        assertEquals(1, result.createdCount)
        assertEquals(2, result.failedRows.size)
        assertTrue(manager.items.value.any { it.name == "Agua 500ml" })
    }

    @Test
    fun loadAnalytics_setsDashboardMetrics() = runTest {
        val api = FakeEspressoApi()
        api.analyticsResponse = DashboardAnalyticsDto(
            financial = FinancialSummaryDto(totalRevenue = "12345.00")
        )
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        manager.loadAnalytics(AnalyticsRangePreset.TODAY)

        assertEquals("12345.00", manager.analytics.value?.financial?.totalRevenue)
        assertNull(manager.analyticsError.value)
    }

    @Test
    fun loadAnalytics_whenForbidden_setsOwnerOnlyError() = runTest {
        val api = FakeEspressoApi()
        api.mockAnalyticsSuccess = false
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        manager.loadAnalytics(AnalyticsRangePreset.LAST_7_DAYS)

        assertNull(manager.analytics.value)
        assertTrue(manager.analyticsError.value?.contains("Propietario") == true)
    }

    @Test
    fun checkoutCash_forwardsDiscountCode() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.addToCart(api.items.first())

        manager.checkout("cash", discountCode = "PROMO10")

        assertEquals("PROMO10", api.lastDirectOrderRequest?.discountCode)
    }

    @Test
    fun startQrPayment_forwardsDiscountCode() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.addToCart(api.items.first())

        manager.startQrPayment(discountCode = "VERANO2026")

        assertEquals("VERANO2026", api.lastPaymentSessionRequest?.discountCode)
    }

    @Test
    fun applyDiscountCode_setsPreviewWhenEligible() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.addToCart(api.items.first())

        val applied = manager.applyDiscountCode(" promo10 ")

        assertTrue(applied)
        assertEquals("PROMO10", api.lastDiscountPreviewRequest?.discountCode)
        assertEquals("3150.00", manager.discountPreview.value?.total)
        assertNull(manager.discountError.value)
    }

    @Test
    fun scanDiscountUsesCanonicalCodeWithoutAddingAnItemOrOpeningProductRegistration() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.onBarcodeScanned("001EPC")
        assertNull(api.lastDiscountPreviewRequest)
        manager.addToCart(api.items.first())
        val lines = manager.cart.value
        manager.onBarcodeScanned("001EPC")
        assertEquals("PROMO10", manager.discountPreview.value?.code)
        api.mockDiscountEligible = false
        api.mockDiscountReason = "DISCOUNT_EXPIRED"
        manager.onBarcodeScanned("001EPC")
        assertNull(manager.discountPreview.value)
        assertEquals("El cupón está vencido.", manager.statusMessage.value)
        assertEquals(lines, manager.cart.value)
        assertNull(manager.pendingLookup.value)
    }

    @Test
    fun applyDiscountCode_mapsIneligibilityReason() = runTest {
        val api = FakeEspressoApi()
        api.mockDiscountEligible = false
        api.mockDiscountReason = "DISCOUNT_EXPIRED"
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.addToCart(api.items.first())

        val applied = manager.applyDiscountCode("VENCIDO")

        assertFalse(applied)
        assertNull(manager.discountPreview.value)
        assertEquals("El cupón está vencido.", manager.discountError.value)
    }

    @Test
    fun bulkCreateItems_savesDrafts() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)

        manager.bulkCreateItems(
            rows = listOf(BulkProductRow(name = "Producto Nuevo", price = "1500")),
            categoryId = "cat-1"
        )

        assertEquals("draft", api.lastCatalogItemRequest?.status)
        assertEquals("draft", manager.items.value.first { it.name == "Producto Nuevo" }.status)
    }

    @Test
    fun publishDrafts_publishesCategoryBeforeItems() = runTest {
        val api = FakeEspressoApi()
        api.categories.add(
            com.komanda.kiosk.core.network.CatalogCategoryDto(
                id = "cat-draft",
                name = "Categoría Borrador",
                status = "draft"
            )
        )
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()
        manager.bulkCreateItems(
            rows = listOf(BulkProductRow(name = "Producto Borrador", price = "2200")),
            categoryId = "cat-draft"
        )

        val result = manager.publishDrafts()

        assertEquals(1, result.publishedCategories)
        assertEquals(1, result.publishedItems)
        assertEquals("active", manager.categories.value.first { it.id == "cat-draft" }.status)
        assertEquals("active", manager.items.value.first { it.name == "Producto Borrador" }.status)
    }

    @Test
    fun quickCreateItem_savesDraft() = runTest {
        val api = FakeEspressoApi()
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        val success = manager.quickCreateItem(
            name = "Alfajor Nuevo",
            price = "1800",
            categoryId = "cat-1",
            barcode = "7790000000001"
        )

        assertTrue(success)
        assertEquals("draft", api.lastCatalogItemRequest?.status)
        assertEquals("draft", manager.items.value.first { it.name == "Alfajor Nuevo" }.status)
    }

    @Test
    fun scaleBarcode_invalidExpressCheckDigitCannotChargeOrFallBackToAUnit() = runTest {
        val api = object : FakeEspressoApi() {
            override suspend fun lookupBarcode(tenantId: String, barcode: String): Response<BarcodeLookupResponseDto> {
                throw AssertionError("Invalid label reached barcode lookup")
            }
        }
        api.items[0] = api.items.first().copy(itemType = "weighted", barcode = "99954")
        api.items[1] = api.items[1].copy(itemType = "unit", barcode = "2299954420005")
        val manager = EspressoManager("tenant-1", "Kiosco", api)
        manager.loadCatalog()
        manager.onBarcodeScanned("2299954420005")

        assertTrue(manager.cart.value.isEmpty())
        assertNull(manager.lastScannedProduct.value)
        assertNull(manager.pendingLookup.value)
        assertTrue(manager.statusMessage.value.orEmpty().contains("inválida"))
        assertEquals("", ScaleBarcodeParser.normalizePlu("2299954420005"))
    }

    @Test
    fun scaleBarcode_fourPrintedTotalsReachDiscountsQrAndCashAsSeparateLines() = runTest {
        val api = FakeEspressoApi()
        val product = api.items.first().copy(itemType = "weighted")
        api.items[0] = product.copy(name = "Gomitas", barcode = "99954")
        api.items.add(product.copy(id = "cheese", name = "Queso rallado", barcode = "78596", price = "50000.00"))
        api.items.add(product.copy(id = "meat", name = "Carne", barcode = "54322", price = "35000.00"))
        val manager = EspressoManager("tenant-1", "Kiosco", api)
        manager.loadCatalog()

        val labels = listOf("2299954420004", "2278596350009", "22785963000004", "22543224507500")
        val expected = listOf("4200.00", "3500.00", "30000.00", "45075.00")
        labels.forEachIndexed { index, code ->
            manager.onBarcodeScanned(code)
            assertEquals(code, expected[index], manager.lastScannedProduct.value?.price)
        }
        val lines = manager.cart.value
        assertEquals(listOf("99954", "78596", "78596", "54322"), lines.map { it.item.barcode })
        assertEquals(expected, lines.map { it.calculatedSubtotalFormatted })
        assertTrue(lines.all { it.quantity == 1 })
        assertEquals(82775.0, manager.totalAmount, 0.0)

        manager.applyDiscountCode("PROMO10")
        assertEquals(expected, api.lastDiscountPreviewRequest?.items?.map { it.calculatedSubtotal })
        manager.startQrPayment()
        assertEquals(expected, api.lastPaymentSessionRequest?.items?.map { it.calculatedSubtotal })
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "cancelled")
        manager.cancelQrPayment("att-123")
        manager.checkout("cash")
        assertEquals(expected, api.lastDirectOrderRequest?.items?.map { it.calculatedSubtotal })
    }

    @Test
    fun changingTheCatalogReferenceDoesNotRepriceAnExistingScaleLabel() = runTest {
        val api = FakeEspressoApi()
        val meat = api.items.first().copy(
            itemType = "weighted", barcode = "54322", name = "Colita", price = "35000.00"
        )
        api.items[0] = meat
        val manager = EspressoManager("tenant-1", "Marisma", api)
        manager.loadCatalog()
        manager.onBarcodeScanned("22543224507500")
        assertNull(manager.editCatalogItem(meat, meat.name, "50.000", "cat-1"))
        manager.onBarcodeScanned("22543224507500")
        assertEquals(listOf("35000.00", "50000.00"), manager.cart.value.map { it.item.price })
        assertEquals(listOf("45075.00", "45075.00"), manager.cart.value.map { it.calculatedSubtotalFormatted })
        assertEquals(90150.0, manager.totalAmount, 0.0)
    }

    @Test
    fun scaleBarcode_express22UsesTenthsOnlyForItsOwnPresetAndPrefix() {
        for ((code, amount) in listOf(
            "2299954420004" to "4200.00", "2278596350009" to "3500.00",
            "2299954420370" to "4203.70", "2299954000015" to "0.10",
            "22785963000004" to "30000.00", "225432212345678" to "123456.70"
        )) {
            assertEquals(code, amount, ScaleBarcodeParser.parse(code, "express_retail")?.calculatedSubtotalFormatted)
            assertNull(ScaleBarcodeParser.parse(code, null))
        }
        assertEquals("42000.00", ScaleBarcodeParser.parse("2099954420000", "express_retail")?.calculatedSubtotalFormatted)
        assertEquals("40000.00", ScaleBarcodeParser.parse("2299954400006", "gastronomy")?.calculatedSubtotalFormatted)
    }

    @Test
    fun scaleBarcode_extendedExpressLabelsKeepFullAmountThroughCheckout() = runTest {
        val api = FakeEspressoApi()
        api.items[0] = api.items.first().copy(itemType = "weighted", barcode = "54322", price = "35000.00")
        val manager = EspressoManager("tenant-1", "Kiosco", api, tenantPreset = "express_retail")
        manager.loadCatalog()

        manager.onBarcodeScanned("22543224507500")
        assertEquals("35000.00", manager.cart.value.single().item.price)
        assertEquals("45075.00", manager.lastScannedProduct.value?.price)
        assertEquals(45075.0, manager.totalAmount, 0.0)
        manager.onBarcodeScanned("225432212345678")
        val expected = listOf("45075.00", "123456.70")
        assertEquals(expected, manager.cart.value.map { it.calculatedSubtotalFormatted })
        assertEquals(168531.70, manager.totalAmount, 0.00001)
        assertTrue(manager.cart.value.all { it.quantity == 1 && it.item.barcode == "54322" })

        manager.applyDiscountCode("PROMO10")
        assertEquals(expected, api.lastDiscountPreviewRequest?.items?.map { it.calculatedSubtotal })
        manager.startQrPayment()
        assertEquals(expected, api.lastPaymentSessionRequest?.items?.map { it.calculatedSubtotal })
        api.mockPaymentStatusResponse = KioskPaymentStatusResponse(status = "cancelled")
        manager.cancelQrPayment("att-123")
        manager.checkout("cash")
        assertEquals(expected, api.lastDirectOrderRequest?.items?.map { it.calculatedSubtotal })
    }

    @Test
    fun scaleBarcode_extendedFormatIsLimitedToExpress22AndRejectsInvalidFields() = runTest {
        assertEquals("54322", ScaleBarcodeParser.normalizePlu("22543224507500"))
        assertEquals("40075.00", ScaleBarcodeParser.parse("22543224007500")?.calculatedSubtotalFormatted)
        assertEquals("54322", ScaleBarcodeParser.normalizePlu("225432212345678"))
        assertEquals("0.10", ScaleBarcodeParser.parse(" 22543220000019 ")?.calculatedSubtotalFormatted)
        assertEquals("999999.90", ScaleBarcodeParser.parse("225432299999999")?.calculatedSubtotalFormatted)
        assertNull(ScaleBarcodeParser.parse("22543224007500", "gastronomy"))
        assertNull(ScaleBarcodeParser.parse("225432212345678", null))
        for (code in listOf("20543224007500", "22543224X07500", "2254322400750000")) {
            assertNull(ScaleBarcodeParser.parse(code))
        }
        val manager = EspressoManager("tenant-1", "Kiosco", FakeEspressoApi())
        for (code in listOf(
            "2254322000004", "22543220000000", "22543220000001", "225432200000000", "225432200000009",
            "2200000000019", "22000004007500", "220000012345678"
        )) {
            assertNull(ScaleBarcodeParser.parse(code))
            manager.onBarcodeScanned(code)
            assertTrue(manager.cart.value.isEmpty())
            assertNull(manager.pendingLookup.value)
        }
    }

    @Test
    fun scaleBarcode_remoteLookup_keepsEachLabelAmount() = runTest {
        val api = object : FakeEspressoApi() {
            override suspend fun lookupBarcode(tenantId: String, barcode: String): Response<BarcodeLookupResponseDto> {
                val item = items.first().copy(itemType = "weighted", barcode = "00123", price = "4000.00")
                return Response.success(BarcodeLookupResponseDto(source = "tenant", item = item))
            }
        }
        val manager = EspressoManager("tenant-2", "Otro local", api, tenantPreset = "express_retail")
        manager.onBarcodeScanned("2200123024503")
        manager.onBarcodeScanned("22001230000090")
        assertEquals(listOf("245.00", "0.90"), manager.cart.value.map { it.calculatedSubtotalFormatted })
        assertEquals(245.90, manager.totalAmount, 0.00001)
        manager.clearCart()
        manager.onBarcodeScanned("22001234007500")
        manager.onBarcodeScanned("220012312345678")
        assertEquals(listOf("40075.00", "123456.70"), manager.cart.value.map { it.calculatedSubtotalFormatted })
    }

    @Test
    fun scaleBarcode_twoScansSamePluDifferentAmounts_createsIndependentLines() = runTest {
        val api = FakeEspressoApi()
        api.items.add(
            CatalogItemDto(
                id = "item-weighted-1",
                name = "Queso Tybo",
                price = "12000.00",
                categoryId = "cat-1",
                itemType = "weighted",
                barcode = "00123",
                status = "active"
            )
        )
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("2000123024509")
        manager.onBarcodeScanned("2000123018003")

        assertEquals(2, manager.cart.value.size)
        assertEquals(2450.0, manager.cart.value[0].lineTotal, 0.01)
        assertEquals(1800.0, manager.cart.value[1].lineTotal, 0.01)
        assertEquals(4250.0, manager.totalAmount, 0.01)

        // Verify QR payment session forwards calculatedSubtotal for each weighted line
        manager.startQrPayment()
        val qrItems = api.lastPaymentSessionRequest?.items
        assertEquals(2, qrItems?.size)
        assertEquals("2450.00", qrItems?.get(0)?.calculatedSubtotal)
        assertEquals("1800.00", qrItems?.get(1)?.calculatedSubtotal)

        manager.checkout("cash")
        val orderItems = api.lastDirectOrderRequest?.items
        assertEquals(2, orderItems?.size)
        assertEquals("2450.00", orderItems?.get(0)?.calculatedSubtotal)
        assertEquals("1800.00", orderItems?.get(1)?.calculatedSubtotal)
    }

    @Test
    fun scaleBarcode_normalizePlu_extractsD3ToD7FromScaleEan13AndRejectsInvalidPlu() {
        assertEquals("00123", com.komanda.kiosk.ui.ScaleBarcodeParser.normalizePlu("2000123024509"))
        assertEquals("00123", com.komanda.kiosk.ui.ScaleBarcodeParser.normalizePlu("123"))
        assertEquals("", com.komanda.kiosk.ui.ScaleBarcodeParser.normalizePlu("00000"))
        assertEquals("", com.komanda.kiosk.ui.ScaleBarcodeParser.normalizePlu("abc"))
    }

    @Test
    fun scaleBarcode_invalidCheckDigitOrZeroAmount_isRejected() = runTest {
        val api = FakeEspressoApi()
        api.items.add(
            CatalogItemDto(
                id = "item-weighted-1",
                name = "Queso Tybo",
                price = "12000.00",
                categoryId = "cat-1",
                itemType = "weighted",
                barcode = "00123",
                status = "active"
            )
        )
        val manager = EspressoManager(tenantId = "tenant-1", tenantName = "Kiosco Express", api = api)
        manager.loadCatalog()

        manager.onBarcodeScanned("2000123024500")
        assertEquals(0, manager.cart.value.size)

        manager.onBarcodeScanned("2000123000008")
        assertEquals(0, manager.cart.value.size)
    }
}
