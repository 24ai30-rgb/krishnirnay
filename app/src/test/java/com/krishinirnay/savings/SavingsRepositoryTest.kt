package com.krishinirnay.savings

import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.savedThisMonth
import com.krishinirnay.core.designsystem.strings.savingsNone
import com.krishinirnay.core.mock.DemoHistory
import com.krishinirnay.core.savings.Savings
import com.krishinirnay.core.savings.SavingsRepository
import com.krishinirnay.core.savings.SavingsState
import com.krishinirnay.testutil.InMemoryDataStore
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavingsRepositoryTest {
    private val farm = FarmStores(InMemoryDataStore(), CoroutineScope(UnconfinedTestDispatcher()))
    private val mode = MutableStateFlow(AppMode.LIVE)
    private val savings = SavingsRepository(farm, mockk<SettingsRepository> { every { appMode } returns mode })

    private suspend fun ready() = savings.state.first { it is SavingsState.Ready } as SavingsState.Ready
    private fun millis(day: LocalDate) = day.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `real savings need the farmer's own numbers`() = runTest {
        assertEquals(SavingsState.NeedsFarmSetup, savings.state.first())
    }

    @Test
    fun `the sample months show in Mock Mode only`() = runTest {
        val setUpToday = FarmSettings(irrigationEveryDays = 7, hoursPerIrrigation = 4f, savedAtMillis = millis(LocalDate.now()))
        farm.settings.update { setUpToday }
        DemoHistory(farm).fill()

        assertEquals(0f, ready().months.sumOf { it.saved.hours.toDouble() }.toFloat(), 0f)
        mode.value = AppMode.MOCK
        assertTrue(ready().demo && ready().months.sumOf { it.saved.hours.toDouble() } > 20)
    }

    @Test
    fun `filling the sample months again replaces them and keeps real records`() = runTest {
        farm.waterings.update { listOf(WateringRecord(5, demo = false)) }
        DemoHistory(farm).fill()
        val once = farm.waterings.read().size to farm.dailyAdvice.read().size
        DemoHistory(farm).fill()
        assertEquals(once, farm.waterings.read().size to farm.dailyAdvice.read().size)
        assertEquals(1, farm.waterings.read().count { !it.demo })
    }

    @Test
    fun `only the last answer of a day counts`() = runTest {
        savings.noteAdvice(IrrigationAction.IRRIGATE, demo = false)
        savings.noteAdvice(IrrigationAction.SKIP_RAIN, demo = false)
        savings.noteAdvice(IrrigationAction.IRRIGATE, demo = true)
        assertEquals(listOf(IrrigationAction.SKIP_RAIN), farm.dailyAdvice.read().filter { !it.demo }.map { it.action })
    }

    @Test
    fun `the card says only what can be worked out, rounded`() {
        val s = EnglishStrings
        assertEquals("This month you saved 1,23,500 litres of water and ₹90.", s.savedThisMonth(Savings(6f, 123_456f, 18f, 89.6f)))
        assertEquals("This month you saved 900 litres of water.", s.savedThisMonth(Savings(1f, 900f, null, null)))
        assertEquals("This month you saved 4.0 hours of pumping.", s.savedThisMonth(Savings(4f, null, null, null)))
        assertEquals(s.savingsNone, s.savedThisMonth(Savings(0f, 0f, 0f, 0f)))
        assertEquals("इस महीने आपने 900 लीटर पानी बचाया।", HindiStrings.savedThisMonth(Savings(1f, 900f, null, null)))
    }
}
