package com.komanda.kiosk.core.network

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class DirectOrderItemRequest(
    val kind: String = "item",
    val resourceId: String,
    val itemType: String? = null,
    val quantity: Int = 1,
    val note: String? = null,
    val calculatedSubtotal: String? = null
)

@JsonClass(generateAdapter = true)
data class DirectOrderCustomerRequest(
    val name: String,
    val phone: String? = null
)

@JsonClass(generateAdapter = true)
data class CreateDirectOrderRequest(
    val items: List<DirectOrderItemRequest>,
    val customer: DirectOrderCustomerRequest,
    val notes: String? = null,
    val tender: String? = null,
    val paymentStatus: String? = null,
    val discountCode: String? = null
)

@JsonClass(generateAdapter = true)
data class OrderLineDto(
    val id: String = "",
    val name: String = "",
    val itemType: String = "unit",
    val quantity: Int = 1,
    val unitPrice: String = "0.00",
    val lineTotal: String = "0.00"
)

@JsonClass(generateAdapter = true)
data class OrderDto(
    val id: String,
    val tenantId: String,
    val locationId: String,
    val purchaseNumber: String,
    val fulfillmentStatus: String,
    val paymentStatus: String,
    val source: String,
    val notes: String? = null,
    val lines: List<OrderLineDto> = emptyList(),
    val subtotal: String = "0.00",
    val discountTotal: String = "0.00",
    val total: String = "0.00",
    val currency: String = "ARS",
    val tender: String? = null,
    val version: Int = 0,
    val createdAt: String? = null
)

@JsonClass(generateAdapter = true)
data class CatalogCategoryDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val status: String = "active",
    val version: Int = 1
)

@JsonClass(generateAdapter = true)
data class CatalogItemDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val price: String,
    val categoryId: String? = null,
    val itemType: String = "unit",
    val barcode: String? = null,
    val isGeneric: Boolean = false,
    val genericIcon: String? = null,
    val trackStock: Boolean = false,
    val stockQuantity: Int = 0,
    val status: String = "active",
    val version: Int = 1
)

@JsonClass(generateAdapter = true)
data class CreateCategoryRequest(
    val name: String,
    val description: String? = null,
    val status: String = "draft"
)

@JsonClass(generateAdapter = true)
data class CreateCatalogItemRequest(
    val categoryId: String,
    val name: String,
    val price: String,
    val currency: String = "ARS",
    val itemType: String = "unit",
    val barcode: String? = null,
    val isGeneric: Boolean = false,
    val genericIcon: String? = null,
    val trackStock: Boolean = false,
    val stockQuantity: Int = 0,
    val status: String = "draft"
)

@JsonClass(generateAdapter = true)
data class UpdateCatalogItemRequest(
    val itemType: String? = null,
    val barcode: String? = null,
    val status: String? = null,
    val version: Int? = null,
    val name: String? = null,
    val price: String? = null,
    val categoryId: String? = null
)

@JsonClass(generateAdapter = true)
data class UpdateCatalogCategoryRequest(
    val status: String? = null,
    val version: Int? = null
)

@JsonClass(generateAdapter = true)
data class BarcodeSuggestionDto(
    val name: String,
    val suggestedCategory: String? = null,
    val imageUrl: String? = null,
    val brand: String? = null
)

@JsonClass(generateAdapter = true)
data class BarcodeLookupResponseDto(
    val source: String, // "tenant", "global", "external", "none"
    val item: CatalogItemDto? = null,
    val suggestion: BarcodeSuggestionDto? = null,
    val discountCode: String? = null
)

@JsonClass(generateAdapter = true)
data class CatalogResponse<T>(
    val data: List<T>
)

@JsonClass(generateAdapter = true)
data class CashShiftDto(
    val id: String,
    val tenantId: String,
    val openingBalance: String,
    val closingBalance: String? = null,
    val expectedCash: String? = null,
    val currentCashSales: String? = null,
    val orderCount: Int = 0,
    val status: String, // "open" | "closed"
    val openedAt: String,
    val closedAt: String? = null,
    val notes: String? = null
)

@JsonClass(generateAdapter = true)
data class CashShiftResponse(
    val data: CashShiftDto?
)

@JsonClass(generateAdapter = true)
data class OpenCashShiftRequest(
    val openingBalance: String,
    val notes: String? = null
)

@JsonClass(generateAdapter = true)
data class CloseCashShiftRequest(
    val closingBalance: String,
    val notes: String? = null
)
