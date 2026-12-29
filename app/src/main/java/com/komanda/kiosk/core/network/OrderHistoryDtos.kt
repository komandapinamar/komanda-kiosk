package com.komanda.kiosk.core.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class OrderHistoryPage(
    val data: List<HistoryOrder>,
    val nextCursor: String? = null
)

@JsonClass(generateAdapter = true)
data class HistoryOrder(
    val id: String,
    val purchaseNumber: String,
    val customerName: String,
    val fulfillmentStatus: String,
    val paymentStatus: String,
    val total: String,
    val currency: String,
    val updatedAt: String,
    val version: Int,
    val changes: List<OrderChange> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OrderChange(
    val fromStatus: String? = null,
    val toStatus: String?,
    val occurredAt: String,
    val reason: String? = null
)

@JsonClass(generateAdapter = true)
data class RefundCashRequest(val reason: String, val operatorNote: String)

@JsonClass(generateAdapter = true)
data class RefundCashResponse(
    val orderId: String,
    val paymentStatus: String,
    val fulfillmentStatus: String,
    val cashMovementId: String? = null
)
