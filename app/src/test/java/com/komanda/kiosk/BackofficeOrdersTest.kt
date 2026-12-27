package com.komanda.kiosk

import com.komanda.kiosk.core.network.*
import com.komanda.kiosk.ui.*
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class BackofficeOrdersTest {
    private val order = OrderDto(
        id = "64b1a0ac-9fe3-494b-a7cc-76117720a4d7", tenantId = "local", locationId = "sucursal",
        purchaseNumber = "42", fulfillmentStatus = "ready", paymentStatus = "paid", source = "admin_direct",
        tender = "cash", version = 3, total = "1250.50"
    )
    private val receipt = RefundCashResponse(order.id, "refunded", "cancelled", "movement")
    private val staff = StaffSession("operator", "employee", "staff@example.test")
    private var session: StaffSession? = staff
    private var current = order
    private var onDetail: suspend () -> Unit = {}
    private var reply: suspend () -> Response<RefundCashResponse> = { Response.success(receipt) }
    private val requests = mutableListOf<RefundCashRequest>()
    private val queries = mutableListOf<List<String?>>()
    private val api = object : FakeEspressoApi() {
        override suspend fun orderHistory(tenantId: String, query: String?, status: String?, cursor: String?): Response<OrderHistoryPage> {
            queries.add(listOf(tenantId, query, status, cursor))
            return Response.success(OrderHistoryPage(emptyList(), "next"))
        }

        override suspend fun orderDetail(tenantId: String, orderId: String): Response<OrderDto> {
            assertEquals(order.id, orderId)
            assertEquals(order.tenantId, tenantId)
            onDetail()
            return Response.success(current)
        }

        override suspend fun refundCash(
            tenantId: String, orderId: String, idempotencyKey: String, version: Int, body: RefundCashRequest
        ): Response<RefundCashResponse> {
            assertEquals(order.tenantId, tenantId)
            assertEquals(order.id, orderId)
            assertEquals(order.id, idempotencyKey)
            assertEquals(order.version, version)
            requests.add(body)
            return reply()
        }
    }
    private val orders = BackofficeOrders(order.tenantId, api) { session }

    @Test fun historyRequiresActiveStaffAndForwardsFiltersAndCursor() = runTest {
        val manager = EspressoManager("local", "Test", api)
        assertTrue(runCatching { manager.orderHistory.history("", null, null) }.isFailure)
        manager.startStaffSession("id", "viewer", "viewer@example.test")
        assertTrue(runCatching { manager.orderHistory.detail(order.id) }.isFailure)
        assertEquals(RefundResult.DENIED, manager.orderHistory.refund(order, "error"))
        assertTrue(queries.isEmpty())
        for (role in listOf("owner", "admin", "employee")) {
            manager.startStaffSession("operator", role, staff.operatorEmail)
            val page = manager.orderHistory.history("  #42  ", "ready", null)
            assertEquals(listOf("local", "#42", "ready", null), queries.last())
            manager.orderHistory.history(" ", null, page.nextCursor)
            assertEquals(listOf("local", null, null, "next"), queries.last())
        }
        manager.endStaffSession()
        assertEquals(RefundResult.DENIED, manager.orderHistory.refund(order, "error"))
        assertTrue(requests.isEmpty())
    }

    @Test fun onlyPaidActiveCashFromThisTenantCanBeRefunded() = runTest {
        listOf("approved", "preparing", "ready").forEach { assertNull(order.copy(fulfillmentStatus = it).refundRestriction()) }
        for (invalid in listOf(
            order.copy(tender = null), order.copy(tender = "mercadopago"), order.copy(tender = "posnet"),
            order.copy(fulfillmentStatus = "cancelled"), order.copy(fulfillmentStatus = "delivered"),
            order.copy(paymentStatus = "pending"), order.copy(paymentStatus = "verification_required"),
            order.copy(paymentStatus = "refunded"), order.copy(paymentStatus = "failed"),
            order.copy(total = "0.00"), order.copy(total = "-1"), order.copy(total = "??"), order.copy(version = 0)
        )) {
            assertNotNull(invalid.refundRestriction())
            assertEquals(RefundResult.CHANGED, orders.refund(invalid, "Error"))
        }
        assertEquals(RefundResult.CHANGED, orders.refund(order.copy(tenantId = "otro"), "Error"))
        current = order.copy(tenantId = "otro")
        assertTrue(runCatching { orders.detail(order.id) }.isFailure)
        current = order.copy(id = "otro")
        assertTrue(runCatching { orders.detail(order.id) }.isFailure)
        assertTrue(requests.isEmpty())
    }

    @Test fun staleOrdersOrChangedOperatorsCannotConfirm() = runTest {
        for (changed in listOf(
            order.copy(version = 4), order.copy(total = "999.00"), order.copy(currency = "USD"),
            order.copy(tender = "mercadopago"), order.copy(fulfillmentStatus = "delivered")
        )) {
            current = changed
            assertEquals(RefundResult.CHANGED, orders.refund(order, "Error"))
        }
        current = order.copy(paymentStatus = "refunded", fulfillmentStatus = "cancelled")
        assertEquals(RefundResult.ALREADY_REFUNDED, orders.refund(order, "Error"))
        current = order
        onDetail = { session = staff.copy(userId = "otro") }
        assertEquals(RefundResult.DENIED, orders.refund(order, "Error"))
        assertTrue(requests.isEmpty())
    }

    @Test fun refundRequiresReasonAndRejectsConcurrentTaps() = runTest {
        for (invalid in listOf("  ", "A".repeat(201))) {
            assertTrue(runCatching { orders.refund(order, invalid) }.exceptionOrNull() is IllegalArgumentException)
        }
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        reply = { started.complete(Unit); finish.await(); Response.success(receipt) }
        val sending = async { orders.refund(order, "  Venta duplicada  ") }
        started.await()
        assertEquals(RefundResult.UNCONFIRMED, orders.refund(order, "Otra"))
        finish.complete(Unit)
        assertEquals(RefundResult.RECORDED, sending.await())
        assertEquals(listOf(RefundCashRequest("Venta duplicada", "Komanda Kiosk · Operador operator")), requests)
    }

    @Test fun retriesNeverClaimSuccessWithoutACorrespondingMovement() = runTest {
        reply = { throw IOException("Lost reply") }
        assertEquals(RefundResult.UNCONFIRMED, orders.refund(order, "Error"))
        for (invalid in listOf(receipt.copy(orderId = "otro"), receipt.copy(cashMovementId = null),
            receipt.copy(paymentStatus = "paid"), receipt.copy(fulfillmentStatus = "ready"))) {
            reply = { Response.success(invalid) }
            assertEquals(RefundResult.UNCONFIRMED, orders.refund(order, "Error"))
        }
        reply = { Response.error(409, "{}".toResponseBody()) }
        assertEquals(RefundResult.CHANGED, orders.refund(order, "Error"))
        reply = { Response.error(403, "{}".toResponseBody()) }
        assertEquals(RefundResult.DENIED, orders.refund(order, "Error"))
        reply = { Response.success(receipt) }
        assertEquals(RefundResult.RECORDED, orders.refund(order, "Error"))
        assertEquals(1, requests.distinct().size)
    }

    @Test fun cancellationReleasesTheLock() = runTest {
        val started = CompletableDeferred<Unit>()
        onDetail = { started.complete(Unit); kotlinx.coroutines.awaitCancellation() }
        val job = async { orders.refund(order, "Error") }
        started.await()
        job.cancelAndJoin()
        assertTrue(requests.isEmpty())
        onDetail = {}
        assertEquals(RefundResult.RECORDED, orders.refund(order, "Error"))
    }

    @Test fun historyDeserializesServerChangesAndPreservesCents() {
        val page = Moshi.Builder().build().adapter(OrderHistoryPage::class.java).fromJson("""
            {"data":[{"id":"one","purchaseNumber":"42","customerName":"Julia","total":"1250.50",
              "currency":"ARS","version":2,"updatedAt":"2026-12-27T10:00:00Z","fulfillmentStatus":"cancelled",
              "paymentStatus":"refunded","changes":[
                {"sequence":"1","fromStatus":null,"toStatus":"ready","occurredAt":"2026-12-27T09:00:00Z"},
                {"sequence":"2","fromStatus":"ready","toStatus":"cancelled","reason":"Error","occurredAt":"2026-12-27T10:00:00Z"}
              ],"revert":null}],"nextCursor":"2026-12-27T10:00:00Z|one"}
        """.trimIndent())!!
        val row = page.data.single()
        assertEquals("Error", row.changes.last().reason)
        assertEquals("$ 1.250,50", orderAmount(row.total, row.currency))
        assertEquals("2026-12-27T10:00:00Z|one", page.nextCursor)
    }
}
