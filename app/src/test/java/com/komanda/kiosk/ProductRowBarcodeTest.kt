package com.komanda.kiosk

import com.komanda.kiosk.ui.EditableProductRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProductRowBarcodeTest {
    @Test fun scaleLabelSelectsWeightedAndExtractsPlu() {
        for (code in listOf("2299954200002", "22999544007500", "229995412345678")) {
            val row = EditableProductRow(trackStock = true).withBarcode(code)
            assertEquals("weighted", row.itemType)
            assertEquals("99954", row.barcode)
            assertFalse(row.trackStock)
        }
    }

    @Test fun ambiguousOrInvalidCodePreservesSelectedType() {
        val row = EditableProductRow(trackStock = true)
        for (code in listOf("99954", "2299954200003", "7791234567898")) {
            assertEquals(row.copy(barcode = code), row.withBarcode(code))
        }
    }
}
