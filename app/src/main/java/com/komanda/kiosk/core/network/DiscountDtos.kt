package com.komanda.kiosk.core.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DiscountSummary(val id: String, val code: String, val name: String, val epc: String?, val version: Int, val status: String)

@JsonClass(generateAdapter = true)
data class DiscountPage(val items: List<DiscountSummary>, val total: Int)

@JsonClass(generateAdapter = true)
data class NewDiscount(
    val code: String, val name: String, val epc: String, val description: String?,
    val discountType: String, val discountValue: String, val minOrderAmount: String,
    val maxRedemptions: Int?, val startsAt: String?, val endsAt: String?,
    val scope: String, val applicableTender: String, val isActive: Boolean,
    val targetCategoryIds: List<String>, val targetItemIds: List<String>
)
