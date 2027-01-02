package com.komanda.kiosk

import com.komanda.kiosk.core.network.DashboardAnalyticsDto
import com.komanda.kiosk.ui.bySalesAmount
import com.komanda.kiosk.ui.matchingSales
import com.squareup.moshi.Moshi
import org.junit.Assert.*
import org.junit.Test

class BackofficeProductSalesTest {
    private val adapter = Moshi.Builder().build().adapter(DashboardAnalyticsDto::class.java)

    @Test
    fun fullListIncludesProductsBeyondBothRankingsAndSortsDecimalAmounts() {
        val products = (1..11).joinToString(",") {
            """{"sourceItemId":"$it","productName":"Agua $it","totalQuantity":2,"totalRevenue":"900.00"}"""
        }
        val report = adapter.fromJson(
            """{
                "topProducts":{"byQuantity":[{"productName":"Agua 1"}]},
                "productSales":[
                    $products,
                    {"sourceComboId":"desayuno","sourceItemId":null,"productName":"Café y tostadas",
                     "categoryName":"Menús","totalQuantity":1,"totalRevenue":"1200.50"}
                ]
            }"""
        )!!
        val sales = checkNotNull(report.productSales)
        assertEquals(12, sales.size)
        assertEquals(23, sales.sumOf { it.totalQuantity })
        val combo = sales.matchingSales(" CAFE ").single()
        assertEquals("desayuno", combo.sourceComboId)
        assertEquals(combo, sales.matchingSales("menus").single())
        assertEquals(combo, sales.bySalesAmount().first())
        assertEquals(combo, sales.last())
        assertTrue(sales.matchingSales("inexistente").isEmpty())
        assertEquals(sales, sales.matchingSales("  "))
    }

    @Test
    fun distinguishesMissingReportFromPeriodWithNoSales() {
        val legacy = adapter.fromJson("""{"topProducts":{"byQuantity":[{"productName":"Agua"}]}}""")!!
        assertNull(legacy.productSales)
        assertEquals("Agua", legacy.topProducts.byQuantity.single().productName)
        assertTrue(adapter.fromJson("""{"productSales":[]}""")!!.productSales!!.isEmpty())
    }
}
