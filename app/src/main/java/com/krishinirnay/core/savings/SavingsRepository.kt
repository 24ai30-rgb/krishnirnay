package com.krishinirnay.core.savings

import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.decision.IrrigationAction
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class MonthSaving(val month: YearMonth, val saved: Savings)

sealed interface SavingsState {
    /** Pump and watering habit are not filled in yet. */
    data object NeedsFarmSetup : SavingsState

    /** [months]: oldest first, the last one is this month. */
    data class Ready(val months: List<MonthSaving>, val demo: Boolean) : SavingsState {
        val thisMonth get() = months.last().saved
    }
}

@Singleton
class SavingsRepository @Inject constructor(private val farm: FarmStores, settings: SettingsRepository) {

    val state: Flow<SavingsState> = combine(farm.settings.flow, farm.dailyAdvice.flow, farm.waterings.flow, settings.appMode) { own, advice, waterings, mode ->
        val demo = mode == AppMode.MOCK
        val mine = advice.filter { it.demo == demo }
        val habit = if (demo && own.hoursPerIrrigation == null) DEMO_HABIT else own
        val hours = habit.hoursPerIrrigation
        val every = habit.irrigationEveryDays
        // Real savings start when the farmer entered the habit; the demo's sample month starts with its first day.
        val from = if (demo) mine.minOfOrNull { it.epochDay }?.let(LocalDate::ofEpochDay) else own.savedAtMillis?.day()
        if (hours == null || every == null) return@combine SavingsState.NeedsFarmSetup
        val today = LocalDate.now()
        val entries = if (from == null) emptyList() else SavingsCalculator.entries(
            hours, every, from, today,
            mine.associate { LocalDate.ofEpochDay(it.epochDay) to it.action },
            waterings.filter { it.demo == demo }.map { Watered(it.atMillis.day(), it.hours) },
        )
        SavingsState.Ready(
            SavingsCalculator.byMonth(entries, YearMonth.from(today), MONTHS).map { (month, saved) -> MonthSaving(month, SavingsCalculator.worth(saved, habit)) },
            demo,
        )
    }

    /** Keeps only the day's last answer; called by the recorder whenever the decision changes. */
    suspend fun noteAdvice(action: IrrigationAction, demo: Boolean, day: LocalDate = LocalDate.now()) {
        val new = DayAdvice(day.toEpochDay(), action, demo)
        if (farm.dailyAdvice.read().lastOrNull { it.demo == demo } == new) return
        farm.dailyAdvice.update { list -> (list.filterNot { it.demo == demo && it.epochDay == new.epochDay } + new).takeLast(MAX_DAYS) }
    }

    companion object {
        const val MONTHS = 6
        private const val MAX_DAYS = 800

        /** Invented numbers for Mock Mode only, always shown with the demo label. */
        val DEMO_HABIT = FarmSettings(pumpHp = 5f, flowLitresPerHour = 20_000f, irrigationEveryDays = 7, hoursPerIrrigation = 4f, tariffRsPerKwh = 5f)
    }
}

internal fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
