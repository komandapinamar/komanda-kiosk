package com.komanda.kiosk

import com.komanda.kiosk.core.network.TenderBreakdownDto
import com.komanda.kiosk.ui.retailPayments
import org.junit.Assert.assertEquals
import org.junit.Test

class RetailPaymentsTest {
    @Test
    fun keepsMercadoPagoAndCashSeparateFromHistoricalPosnet() {
        val cash = TenderBreakdownDto("cash", "900.00", 3)
        val mp = TenderBreakdownDto("mercadopago", "11310.15", 4)
        val rows = listOf(TenderBreakdownDto("posnet", "77.20", 1), cash, mp)
        val result = retailPayments(rows)
        assertEquals(cash, result.cash)
        assertEquals(mp, result.mercadoPago)
        assertEquals(result, retailPayments(rows.reversed()))
    }

    @Test
    fun cashStaysAtZeroWhenOnlyMercadoPagoWasUsed() {
        val mp = TenderBreakdownDto("mercadopago", "123.45", 2)
        val result = retailPayments(listOf(mp))
        assertEquals(mp, result.mercadoPago)
        assertEquals(0, result.cash.ordersCount)
        assertEquals("0.00", result.cash.revenue)
        assertEquals(0, retailPayments(emptyList()).mercadoPago.ordersCount)
        assertEquals("0.00", retailPayments(emptyList()).mercadoPago.revenue)
    }
}
