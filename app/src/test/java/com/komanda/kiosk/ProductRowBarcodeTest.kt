package com.komanda.kiosk

import com.komanda.kiosk.ui.EditableProductRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProductRowBarcodeTest {
    @Test fun scaleLabelSelectsWeightedAndExtractsPlu() {
        val row = EditableProductRow(trackStock = true).withBarcode("2299954200002")
        assertEquals("weighted", row.itemType)
        assertEquals("99954", row.barcode)
        assertFalse(row.trackStock)
    }

    @Test fun ambiguousOrInvalidCodePreservesSelectedType() {
        val row = EditableProductRow(trackStock = true)
        for (code in listOf("99954", "2299954200003", "7791234567898")) {
            assertEquals(row.copy(barcode = code), row.withBarcode(code))
        }
    }
}
