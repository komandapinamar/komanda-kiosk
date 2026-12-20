package com.komanda.kiosk

import com.komanda.kiosk.core.network.TenderBreakdownDto
import com.komanda.kiosk.ui.digitalPayments
import org.junit.Assert.assertEquals
import org.junit.Test

class DigitalPaymentsTest {
    @Test
    fun addsMercadoPagoAndPosnetWithoutCountingCashRegardlessOfOrder() {
        val rows = listOf(
            TenderBreakdownDto("cash", "900.00", 3),
            TenderBreakdownDto("mercadopago", "11310.15", 4),
            TenderBreakdownDto("posnet", "77.20", 1)
        )
        val result = digitalPayments(rows)
        assertEquals("11387.35", result.revenue)
        assertEquals(5, result.ordersCount)
        assertEquals(result, digitalPayments(rows.reversed()))
    }

    @Test
    fun countsMercadoPagoOnItsOwnAndExcludesOtherChannels() {
        val mp = TenderBreakdownDto("mercadopago", "123.45", 2)
        assertEquals("123.45", digitalPayments(listOf(mp)).revenue)
        assertEquals(0, digitalPayments(listOf(TenderBreakdownDto("cash", "15.00", 1))).ordersCount)
        assertEquals(0, digitalPayments(emptyList()).ordersCount)
    }
}
