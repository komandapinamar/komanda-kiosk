package com.komanda.kiosk.ui

import com.komanda.kiosk.core.network.CatalogItemDto
import java.util.UUID

data class EspressoCartLine(
    val lineId: String = UUID.randomUUID().toString(),
    val item: CatalogItemDto,
    val quantity: Int,
    val scaleLabel: ScaleBarcodeData? = null
) {
    val isWeighted: Boolean
        get() = item.itemType == "weighted" || scaleLabel != null

    val calculatedSubtotal: Double?
        get() = scaleLabel?.calculatedSubtotal

    val lineTotal: Double
        get() = calculatedSubtotal ?: (item.price.toDoubleOrNull() ?: 0.0) * quantity

    val calculatedSubtotalFormatted: String?
        get() = scaleLabel?.calculatedSubtotalFormatted
}
