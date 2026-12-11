package com.krishinirnay.market

import com.krishinirnay.core.data.mock.MockMarketRepositoryImpl
import com.krishinirnay.core.data.model.MandiPrice
import com.krishinirnay.core.designsystem.strings.appStringsFor
import com.krishinirnay.core.designsystem.strings.mandiCompareText
import com.krishinirnay.core.designsystem.strings.marketSummary
import com.krishinirnay.core.market.PricePoint
import com.krishinirnay.core.market.PriceSpan
import com.krishinirnay.core.market.PriceTrends
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceTrendsTest {
    private val today = LocalDate.of(2026, 12, 11)
    private fun point(daysAgo: Int, price: Float, market: String = "Nagpur", variety: String? = "H-4") =
        PricePoint(market, variety, today.toEpochDay() - daysAgo, price)

    private fun mandi(name: String, price: Float?, km: Int?, variety: String = "H-4") =
        MandiPrice(name, name, "Maharashtra", "Cotton", variety, null, null, null, null, price, km)

    private fun week(vararg points: PricePoint) = PriceTrends.changePct(points.toList(), "Nagpur", "H-4", PriceSpan.WEEK, today)

    @Test
    fun `change compares two real days of the same mandi and variety`() {
        assertEquals(6, week(point(7, 7000f), point(0, 7420f)))
        assertEquals(-10, week(point(8, 7000f), point(1, 6300f)))
        assertEquals(6, week(point(9, 7000f), point(0, 7420f))) // closed on the exact day, two days beside it counts
        assertNull(week(point(7, 5000f, variety = "Other"), point(7, 5000f, market = "Akola"), point(0, 7420f)))
    }

    @Test
    fun `no change is claimed without a price from that long ago`() {
        assertNull(week())
        assertNull(week(point(0, 7420f)))
        assertNull(week(point(4, 7000f), point(0, 7420f)))
        assertNull("the newest price is too old to say this week", week(point(12, 7000f), point(5, 7420f)))
        assertNull(PriceTrends.changePct(listOf(point(7, 7000f), point(0, 7420f)), "Nagpur", "H-4", PriceSpan.MONTH, today))
    }

    @Test
    fun `merging keeps one price a day, the newer answer, and drops old days`() {
        val merged = PriceTrends.merge(listOf(point(36, 1f), point(3, 2f), point(0, 3f)), listOf(point(0, 4f)), today)
        assertEquals(listOf(2f, 4f), merged.map { it.price })
    }

    @Test
    fun `the three nearest mandis come first, one row each, unknown distance last`() {
        val list = listOf(
            mandi("Far", 9000f, 300), mandi("Home", 7000f, 0), mandi("Home", 7100f, 0, "Other"),
            mandi("Near", 7050f, 60), mandi("Unknown", 9900f, null), mandi("NoPrice", null, 1),
        )
        assertEquals(listOf("Home" to 7100f, "Near" to 7050f, "Far" to 9000f), PriceTrends.nearest(list).map { it.market to it.modalPricePerQuintal })
    }

    @Test
    fun `the comparison names the distance and never tells the farmer to sell or wait`() {
        val s = appStringsFor("en")
        assertEquals(
            "Far pays ₹2000 more per quintal than Home, but it is about 300 km away. Count the transport cost.",
            s.mandiCompareText(listOf(mandi("Home", 7000f, 0), mandi("Far", 9000f, 300))),
        )
        assertEquals("Home has the best price of these mandis.", s.mandiCompareText(listOf(mandi("Home", 7000f, 0), mandi("Near", 6900f, 60))))
        assertNull(s.mandiCompareText(listOf(mandi("Home", 7000f, 0))))
    }

    @Test
    fun `the demo shows a weekly and a monthly change in three languages`() {
        val demo = MockMarketRepositoryImpl().market.value
        val spoken = listOf("en", "hi", "mr").map { appStringsFor(it).marketSummary(demo) }
        assertEquals("Price up 6% this week at Nagpur APMC.", spoken[0][0])
        assertEquals("Price up 7% this month at Nagpur APMC.", spoken[0][1])
        assertTrue(spoken.all { it.size == 3 })
        assertEquals(3, spoken.map { it[0] }.toSet().size)
    }
}
