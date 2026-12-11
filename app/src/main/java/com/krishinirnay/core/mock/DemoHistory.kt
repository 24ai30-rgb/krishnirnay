package com.krishinirnay.core.mock

import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.pump.PumpRun
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.savings.DayAdvice
import com.krishinirnay.core.savings.SavingsRepository
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * One tap fills six sample months, so savings and history can be shown without waiting for them. Invented data:
 * every entry carries `demo = true` and is only ever shown in Mock Mode. Tapping again replaces it.
 */
class DemoHistory @Inject constructor(private val farm: FarmStores) {

    suspend fun fill(today: LocalDate = LocalDate.now()) {
        val weeks = (0 until WEEKS).map { today.minusDays(1L + 7 * it) to PATTERN[it % PATTERN.size] }.reversed()
        farm.dailyAdvice.update { old ->
            old.filterNot { it.demo } + weeks.map { (day, hours) ->
                DayAdvice(day.toEpochDay(), if (hours == null) IrrigationAction.SKIP_RAIN else IrrigationAction.IRRIGATE, demo = true)
            }
        }
        val runs = weeks.mapNotNull { (day, hours) ->
            val start = day.atTime(6, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            hours?.let { PumpRun(start, start + (it * 3_600_000).toLong(), auto = true, stopReason = StopReason.SOIL_WET_ENOUGH, demo = true) }
        }
        farm.pumpRuns.update { old -> runs + old.filterNot { it.demo } }
        farm.waterings.update { old ->
            runs.map { WateringRecord(it.startMillis, it.minutes!! / 60f * SavingsRepository.DEMO_HABIT.flowLitresPerHour!!, demo = true, hours = it.minutes!! / 60f) } +
                old.filterNot { it.demo }
        }
    }

    private companion object {
        const val WEEKS = 26

        /** Hours watered, newest week first; null = skipped because of rain. The habit in DEMO_HABIT is 4 hours. */
        val PATTERN = listOf(null, 3f, 4f, 2.5f)
    }
}
