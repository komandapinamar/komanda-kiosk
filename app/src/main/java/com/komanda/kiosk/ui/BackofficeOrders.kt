package com.komanda.kiosk.ui

import com.komanda.kiosk.core.network.KomandaApi
import com.komanda.kiosk.core.network.OrderDto
import com.komanda.kiosk.core.network.OrderHistoryPage
import com.komanda.kiosk.core.network.RefundCashRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import retrofit2.HttpException
import retrofit2.Response

internal val StaffSession.canManageOrders: Boolean
    get() = userId.isNotBlank() && role in setOf("employee", "admin", "owner")

internal fun OrderDto.refundRestriction(): String? = when {
    paymentStatus == "refunded" -> "El pago ya se devolvió."
    fulfillmentStatus == "cancelled" -> "El pedido está cancelado."
    fulfillmentStatus == "delivered" -> "No se puede devolver un pedido ya entregado."
    paymentStatus != "paid" -> "Solo se pueden devolver ventas cobradas."
    tender != "cash" -> "Solo se pueden devolver pagos en efectivo."
    version < 1 || fulfillmentStatus !in setOf("approved", "preparing", "ready") ||
        total.toBigDecimalOrNull()?.signum() != 1 -> "Esta venta no admite una devolución."
    else -> null
}

internal enum class RefundResult { RECORDED, ALREADY_REFUNDED, CHANGED, DENIED, UNCONFIRMED }

internal class BackofficeOrders(
    private val tenantId: String,
    private val api: KomandaApi,
    private val activeStaff: () -> StaffSession?
) {
    private val refundLock = Mutex()

    private fun requireStaff() = checkNotNull(activeStaff()?.takeIf { it.canManageOrders }) {
        "Ingresá al backoffice con una cuenta del local."
    }

    suspend fun history(query: String, status: String?, cursor: String?): OrderHistoryPage {
        requireStaff()
        return api.orderHistory(tenantId, query.trim().ifBlank { null }, status, cursor).requireBody()
    }

    suspend fun detail(orderId: String): OrderDto {
        requireStaff()
        val order = api.orderDetail(tenantId, orderId).requireBody()
        check(order.tenantId == tenantId && order.id == orderId)
        return order
    }

    suspend fun refund(order: OrderDto, reason: String): RefundResult {
        val operator = activeStaff()?.takeIf { it.canManageOrders } ?: return RefundResult.DENIED
        if (order.tenantId != tenantId || order.refundRestriction() != null) return RefundResult.CHANGED
        require(reason.trim().length in 1..200)
        if (!refundLock.tryLock()) return RefundResult.UNCONFIRMED
        try {
            val current = detail(order.id)
            if (current.paymentStatus == "refunded") return RefundResult.ALREADY_REFUNDED
            if (current.refundRestriction() != null || current.version != order.version || current.total != order.total ||
                current.currency != order.currency || current.purchaseNumber != order.purchaseNumber
            ) return RefundResult.CHANGED
            val staff = activeStaff()
            if (staff?.userId != operator.userId || !staff.canManageOrders ||
                staff.authenticatedAtMillis != operator.authenticatedAtMillis
            ) return RefundResult.DENIED

            val response = api.refundCash(
                tenantId, order.id, idempotencyKey = order.id, version = order.version,
                body = RefundCashRequest(reason.trim(), "Komanda Kiosk · Operador ${operator.userId}")
            )
            val result = response.requireBody()
            return if (result.orderId == order.id &&
                result.paymentStatus == "refunded" && result.fulfillmentStatus == "cancelled" &&
                !result.cashMovementId.isNullOrBlank()
            ) RefundResult.RECORDED else RefundResult.UNCONFIRMED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: HttpException) {
            return when (http.code()) {
                401, 403 -> RefundResult.DENIED
                404, 409 -> RefundResult.CHANGED
                else -> RefundResult.UNCONFIRMED
            }
        } catch (_: Exception) {
            return RefundResult.UNCONFIRMED
        } finally {
            refundLock.unlock()
        }
    }

    private fun <T : Any> Response<T>.requireBody(): T {
        if (!isSuccessful) throw HttpException(this)
        return checkNotNull(body())
    }
}
