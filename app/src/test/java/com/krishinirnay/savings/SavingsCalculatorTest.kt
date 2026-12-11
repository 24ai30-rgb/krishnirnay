package com.krishinirnay.savings

import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.decision.IrrigationAction.IRRIGATE
import com.krishinirnay.core.decision.IrrigationAction.SKIP
import com.krishinirnay.core.decision.IrrigationAction.SKIP_RAIN
import com.krishinirnay.core.decision.IrrigationAction.UNKNOWN
import com.krishinirnay.core.savings.SavedHours
import com.krishinirnay.core.savings.SavingsCalculator
import com.krishinirnay.core.savings.Watered
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The farmer here usually waters 4 hours every 5 days and entered that on 1 March. */
class SavingsCalculatorTest {
    private val start = LocalDate.of(2026, 3, 1)
    private fun march(day: Int) = LocalDate.of(2026, 3, day)

    private fun saved(until: Int, advice: Map<Int, IrrigationAction> = emptyMap(), waterings: List<Watered> = emptyList()) =
        SavingsCalculator.entries(4f, 5, start, march(until), advice.mapKeys { march(it.key) }, waterings)

    private fun total(entries: List<SavedHours>) = entries.sumOf { it.hours.toDouble() }.toFloat()

    @Test
    fun `a skip counts once, and only when a watering was due`() {
        assertTrue(saved(5, (1..5).associateWith { SKIP }).isEmpty())
        assertEquals(listOf(SavedHours(march(6), 4f)), saved(10, (1..10).associateWith { SKIP }))
        assertEquals(listOf(march(6), march(11)), saved(12, (1..12).associateWith { SKIP_RAIN }).map { it.day })
    }

    @Test
    fun `days without a skip advice save nothing`() =
        assertTrue(saved(30, (1..30).associateWith { if (it % 2 == 0) IRRIGATE else UNKNOWN }).isEmpty())

    @Test
    fun `a shorter run saves the difference`() =
        assertEquals(listOf(SavedHours(march(6), 2.5f)), saved(6, waterings = listOf(Watered(march(6), 1.5f))))

    @Test
    fun `the usual run and a longer run save nothing`() {
        assertTrue(saved(6, waterings = listOf(Watered(march(6), 4f))).isEmpty())
        assertTrue(saved(6, waterings = listOf(Watered(march(6), 7f))).isEmpty())
    }

    @Test
    fun `many short runs are not many savings`() {
        // Every day 1 hour instead of 4 hours every 5 days: that is 5 hours in 5 days, nothing saved.
        val daily = (2..31).map { Watered(march(it), 1f) }
        assertEquals(0f, total(saved(31, waterings = daily)), 0.001f)
    }

    @Test
    fun `a skip that only postponed the watering counts for those days only`() {
        // Due on the 6th, skipped, watered as usual on the 8th: two of five days were saved.
        val entries = saved(8, mapOf(6 to SKIP), listOf(Watered(march(8), 4f)))
        assertEquals(4f * 2 / 5, total(entries), 0.001f)
    }

    @Test
    fun `I watered today without a length never adds a saving`() {
        assertEquals(0f, total(saved(6, waterings = listOf(Watered(march(6), null)))), 0.001f)
        assertEquals(1.6f, total(saved(8, mapOf(6 to SKIP), listOf(Watered(march(8), null)))), 0.001f)
    }

    @Test
    fun `nonsense habits give nothing`() {
        val skips = (1..30).associate { march(it) to SKIP }
        assertTrue(SavingsCalculator.entries(0f, 5, start, march(30), skips, emptyList()).isEmpty())
        assertTrue(SavingsCalculator.entries(4f, 0, start, march(30), skips, emptyList()).isEmpty())
    }

    @Test
    fun `water, energy and money follow the formulas`() {
        val farm = FarmSettings(pumpHp = 5f, flowLitresPerHour = 10_000f, tariffRsPerKwh = 6f)
        val worth = SavingsCalculator.worth(3f, farm)
        assertEquals(30_000f, worth.litres!!, 0.1f)
        assertEquals(5 * 0.746f * 3, worth.kwh!!, 0.001f)
        assertEquals(5 * 0.746f * 3 * 6, worth.rupees!!, 0.01f)
    }

    @Test
    fun `a missing number gives a missing answer, never a guess`() {
        assertNull(SavingsCalculator.worth(3f, FarmSettings(pumpHp = 5f)).rupees)
        assertNull(SavingsCalculator.worth(3f, FarmSettings(tariffRsPerKwh = 6f)).rupees)
        assertNull(SavingsCalculator.worth(3f, FarmSettings(pumpHp = 5f)).litres)
    }

    @Test
    fun `months are complete and never negative`() {
        val entries = listOf(SavedHours(LocalDate.of(2026, 1, 30), 4f), SavedHours(LocalDate.of(2026, 2, 2), -2f), SavedHours(march(3), 1f))
        assertEquals(
            listOf(YearMonth.of(2025, 12) to 0f, YearMonth.of(2026, 1) to 4f, YearMonth.of(2026, 2) to 0f, YearMonth.of(2026, 3) to 1f),
            SavingsCalculator.byMonth(entries, YearMonth.of(2026, 3), 4),
        )
    }
}
