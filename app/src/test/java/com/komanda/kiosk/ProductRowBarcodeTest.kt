package com.komanda.kiosk

import com.komanda.kiosk.ui.EditableProductRow
import com.komanda.kiosk.ui.ScaleBarcodeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProductRowBarcodeTest {
    @Test fun scaleLabelSelectsWeightedAndExtractsPlu() {
        for (code in listOf("2099954420000", "2299954420004", "22999544007500", "229995412345678")) {
            val row = EditableProductRow(trackStock = true).withBarcode(code)
            assertEquals("weighted", row.itemType)
            assertEquals("99954", row.barcode)
            assertFalse(row.trackStock)
        }
    }

    @Test fun ambiguousOrInvalidCodePreservesSelectedType() {
        val row = EditableProductRow(trackStock = true)
        for (code in listOf("99954", "2299954420005", "2299954200003", "7791234567898")) {
            assertEquals(row.copy(barcode = code), row.withBarcode(code))
        }
    }

    @Test fun keyboardScannerKeepsTheFullLabelUntilSaving() {
        for (code in listOf("2254322700003", "22543224507500", "225432212345678", "225432212345179")) {
            val row = code.fold(EditableProductRow()) { current, digit ->
                current.withBarcodeInput(current.barcode + digit)
            }
            assertEquals(code, row.barcode)
            assertEquals("weighted", row.itemType)
            assertEquals("54322", ScaleBarcodeParser.normalizePlu(row.barcode))
        }
    }
}
