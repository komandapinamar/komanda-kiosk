package com.komanda.kiosk

import com.komanda.kiosk.core.model.TicketCustomer
import com.komanda.kiosk.core.model.TicketItem
import com.komanda.kiosk.core.model.TicketItemOption
import com.komanda.kiosk.core.model.TicketPayload
import com.komanda.kiosk.core.model.TicketSummary
import com.komanda.kiosk.hardware.printing.EscPosTicketRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EscPosTicketRendererTest {

    private val samplePayload = TicketPayload(
        orderId = "uuid-internal-1234-5678",
        purchaseNumber = "42",
        source = "admin_direct",
        copies = 1,
        tenant = "La Pizzería",
        customer = TicketCustomer(name = "Juan Perez", phone = "1122334455"),
        items = listOf(
            TicketItem(
                id = "item_1",
                name = "Pizza Especial",
                quantity = 2,
                unitPrice = 4500.0,
                lineTotal = 9000.0,
                options = listOf(
                    TicketItemOption(name = "Extra Queso", priceDelta = 500.0)
                )
            )
        ),
        summary = TicketSummary(
            subtotal = 9000.0,
            total = 9500.0
        )
    )

    @Test
    fun `formatMoney formats ARS integers without decimals`() {
        val result = EscPosTicketRenderer.formatMoney(12500.0, "ARS")
        assertEquals("$12.500", result)
    }

    @Test
    fun `formatMoney formats ARS with cents correctly`() {
        val result = EscPosTicketRenderer.formatMoney(12500.50, "ARS")
        assertEquals("$12.500,50", result)
    }

    @Test
    fun `renderKitchenTicket outputs operational focus without prices or internal UUID`() {
        val bytes = EscPosTicketRenderer.renderKitchenTicket(samplePayload)
        val text = String(bytes, Charsets.ISO_8859_1)

        // Header assertions
        assertTrue("Must include KOMANDA primary title", text.contains("KOMANDA"))
        assertTrue("Must include restaurant name", text.contains("LA PIZZERÍA"))
        assertTrue("Must include kitchen role subtitle", text.contains("--- COCINA ---"))
        assertTrue("Must include purchase number", text.contains("Compra #42"))

        // Operational content
        assertTrue("Must include customer name", text.contains("Juan Perez"))
        assertTrue("Must include items and quantities", text.contains("2 x Pizza Especial"))
        assertTrue("Must include options", text.contains("+ Extra Queso"))
        assertTrue("Must include physical total units", text.contains("Total unidades: 2"))

        // Strict exclusions: No prices, no monetary symbols, no internal UUID
        assertFalse("Must not include dollar sign in kitchen ticket", text.contains("$"))
        assertFalse("Must not include price amounts in kitchen ticket", text.contains("9.000") || text.contains("9.500"))
        assertFalse("Must not include internal UUID in kitchen ticket", text.contains("uuid-internal-1234-5678"))
    }

    @Test
    fun `renderCounterTicket outputs commercial receipt with prices and totals`() {
        val bytes = EscPosTicketRenderer.renderCounterTicket(samplePayload)
        val text = String(bytes, Charsets.ISO_8859_1)

        // Header assertions
        assertTrue("Must include KOMANDA primary title", text.contains("KOMANDA"))
        assertTrue("Must include restaurant name", text.contains("LA PIZZERÍA"))
        assertTrue("Must include purchase number", text.contains("Compra #42"))

        // Commercial details
        assertTrue("Must include customer name", text.contains("Juan Perez"))
        assertTrue("Must include items", text.contains("2 x Pizza Especial"))
        assertTrue("Must include line total price", text.contains("$9.000"))
        assertTrue("Must include grand total", text.contains("Total: $9.500"))
        assertTrue("Must include payment status", text.contains("COBRAR EN CAJA"))

        // Branding
        assertTrue("Must include thank you message", text.contains("¡Gracias por su compra!"))
    }

    @Test
    fun `renderCounterTicket with anonymous customer suppresses customer block and cafe ascii`() {
        val anonymousPayload = samplePayload.copy(
            customer = TicketCustomer(name = "", phone = null, address = null)
        )
        val bytes = EscPosTicketRenderer.renderCounterTicket(anonymousPayload)
        val text = String(bytes, Charsets.ISO_8859_1)

        assertFalse("Must not include CLIENTE header", text.contains("CLIENTE"))
        assertFalse("Must not include Sin nombre", text.contains("Sin nombre"))
        assertFalse("Must not include cafe ASCII cup", text.contains(".------."))
        assertTrue("Must include clean thank you message", text.contains("¡Gracias por su compra!"))
    }

    @Test
    fun `renderKioskTestTicket outputs clean totem diagnostic ticket`() {
        val testPayload = TicketPayload(
            orderId = "test-check",
            purchaseNumber = "TEST",
            source = "kiosk_test",
            tenant = "Komanda Kiosk",
            items = listOf(
                TicketItem(
                    id = "test-1",
                    name = "Ticket de Verificación Kiosk",
                    quantity = 1,
                    unitPrice = 100.0,
                    lineTotal = 100.0
                )
            ),
            summary = TicketSummary(subtotal = 100.0, total = 100.0)
        )

        val bytes = EscPosTicketRenderer.renderKioskTestTicket(testPayload)
        val text = String(bytes, Charsets.ISO_8859_1)

        assertTrue("Must include KOMANDA header", text.contains("KOMANDA"))
        assertTrue("Must include Kiosk tenant", text.contains("KOMANDA KIOSK"))
        assertTrue("Must include test ticket subtitle", text.contains("TICKET DE PRUEBA KIOSK"))
        assertTrue("Must include test product name", text.contains("1 x Ticket de Verificación Kiosk"))
        assertTrue("Must include test total", text.contains("TOTAL TEST: $100"))
        assertTrue("Must include test status", text.contains("ESTADO: IMPRESION DE PRUEBA OK"))
        assertTrue("Must include totem mode", text.contains("AUTOSERVICIO / TOTEM KIOSK"))
        assertTrue("Must include ready branding", text.contains("¡KOMANDA KIOSK LISTO!"))
    }

    @Test
    fun `short kiosk items and their full prices fit on one printed line`() {
        listOf(
            EscPosTicketRenderer.renderEspressoCashTicket(samplePayload),
            EscPosTicketRenderer.renderKioskQrApprovedTicket(samplePayload)
        ).forEach { bytes ->
            val line = String(bytes, Charsets.ISO_8859_1).lineSequence().first { "2 x Pizza Especial" in it }
            assertTrue(line.endsWith("$9.000"))
        }
    }

    @Test
    fun `renderEspressoCashTicket outputs prominent cash payment notice`() {
        val bytes = EscPosTicketRenderer.renderEspressoCashTicket(samplePayload)
        val text = String(bytes, Charsets.ISO_8859_1)

        assertTrue("Must include KOMANDA header", text.contains("KOMANDA"))
        assertTrue("Must include AUTOSERVICIO EXPRESS subtitle", text.contains("AUTOSERVICIO EXPRESS"))
        assertTrue("Must include items", text.contains("2 x Pizza Especial"))
        assertTrue("Must include total to pay", text.contains("TOTAL A PAGAR: $9.500"))
        assertTrue("Must include attention notice", text.contains("*** ATENCION ***"))
        assertTrue("Must include cash instruction", text.contains("ACERCARSE A CAJA"))
        assertTrue("Must include cash instruction line 2", text.contains("A REALIZAR EL PAGO"))
        assertTrue("Must include cash instruction line 3", text.contains("EN EFECTIVO"))
    }

    @Test
    fun debinTicketIdentifiesTheCorrectPayment() {
        val bytes = EscPosTicketRenderer.renderKioskQrApprovedTicket(samplePayload, "ref123", byDebin = true)
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("MEDIO DE PAGO: DEBIN SPOT"))
        assertTrue(text.contains("OPERACION DEBIN: ref123"))
        assertTrue(!text.contains("MERCADO PAGO"))
    }

    @Test
    fun `renderKioskQrApprovedTicket outputs commercial details and payment status`() {
        val bytes = EscPosTicketRenderer.renderKioskQrApprovedTicket(samplePayload, paymentId = "mp_pay_998877")
        val text = String(bytes, Charsets.ISO_8859_1)

        assertTrue("Must include KOMANDA header", text.contains("KOMANDA"))
        assertTrue("Must include COMPROBANTE DE COMPRA subtitle", text.contains("COMPROBANTE DE COMPRA"))
        assertTrue("Must include items", text.contains("2 x Pizza Especial"))
        assertTrue("Must include total paid", text.contains("TOTAL PAGADO: $9.500"))
        assertTrue("Must include payment method", text.contains("MEDIO DE PAGO: MERCADO PAGO QR"))
        assertTrue("Must include approved status", text.contains("ESTADO: PAGO APROBADO ONLINE"))
        assertTrue("Must include MP operation id", text.contains("OPERACION MP: mp_pay_998877"))
        assertTrue("Must include thank you message", text.contains("¡GRACIAS POR SU COMPRA!"))
    }

    @Test
    fun `renderEspressoCashTicket and renderKioskQrApprovedTicket format weighted scale items with Balanza label and calculatedSubtotal`() {
        val weightedPayload = TicketPayload(
            orderId = "ord-weighted-1",
            purchaseNumber = "108",
            source = "admin_direct",
            tenant = "Fiambrería Express",
            items = listOf(
                TicketItem(
                    id = "item-w-1",
                    name = "Queso Tybo",
                    quantity = 1,
                    unitPrice = 2450.0,
                    lineTotal = 2450.0,
                    itemType = "weighted"
                ),
                TicketItem(
                    id = "item-w-2",
                    name = "Queso Tybo",
                    quantity = 1,
                    unitPrice = 1800.0,
                    lineTotal = 1800.0,
                    itemType = "weighted"
                )
            ),
            summary = TicketSummary(subtotal = 4250.0, total = 4250.0)
        )

        val cashText = String(EscPosTicketRenderer.renderEspressoCashTicket(weightedPayload), Charsets.ISO_8859_1)
        assertTrue("Cash ticket must include Queso Tybo (Balanza)", cashText.contains("Queso Tybo (Balanza)"))
        assertTrue("Cash ticket must include $2.450 line", cashText.contains("$2.450"))
        assertTrue("Cash ticket must include $1.800 line", cashText.contains("$1.800"))
        assertTrue("Cash ticket must include total $4.250", cashText.contains("TOTAL A PAGAR: $4.250"))

        val qrText = String(EscPosTicketRenderer.renderKioskQrApprovedTicket(weightedPayload, paymentId = "mp_123"), Charsets.ISO_8859_1)
        assertTrue("QR ticket must include Queso Tybo (Balanza)", qrText.contains("Queso Tybo (Balanza)"))
        assertTrue("QR ticket must include $2.450 line", qrText.contains("$2.450"))
        assertTrue("QR ticket must include $1.800 line", qrText.contains("$1.800"))
        assertTrue("QR ticket must include total $4.250", qrText.contains("TOTAL PAGADO: $4.250"))
    }
}
