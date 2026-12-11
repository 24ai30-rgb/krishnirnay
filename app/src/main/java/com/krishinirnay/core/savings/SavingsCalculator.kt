package com.krishinirnay.core.savings

import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.decision.IrrigationAction
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

/** What the engine said about water on one day (the day's last answer). */
@Serializable
data class DayAdvice(val epochDay: Long, val action: IrrigationAction, val demo: Boolean = false)

/** A watering that really happened. [hours] null = the farmer only said "I watered today". */
data class Watered(val day: LocalDate, val hours: Float?)

/** Hours of pumping that were not needed on [day]. Negative: an earlier saving is taken back, see [SavingsCalculator]. */
data class SavedHours(val day: LocalDate, val hours: Float)

/** Null = the farmer has not given the number it needs. */
data class Savings(val hours: Float, val litres: Float?, val kwh: Float?, val rupees: Float?)

/**
 * Compares the farmer's usual watering habit with what happened. Always an estimate, and built to say too little
 * rather than too much:
 * - nothing counts before the day the habit was entered;
 * - a "don't water" day counts only when a watering was due by the usual interval and did not happen;
 * - a watering after it uses up the saving again: if the skip only moved the watering by two days, two days are saved;
 * - the total never grows from a watering of unknown length.
 */
object SavingsCalculator {
    /** 1 horsepower in kilowatt, by definition. Motor losses are left out, so the real bill is a little higher. */
    const val KW_PER_HP = 0.746f

    private val SKIPS = setOf(IrrigationAction.SKIP, IrrigationAction.SKIP_RAIN)

    fun entries(
        usualHours: Float,
        everyDays: Int,
        from: LocalDate,
        until: LocalDate,
        advice: Map<LocalDate, IrrigationAction>,
        waterings: List<Watered>,
    ): List<SavedHours> {
        if (usualHours <= 0f || everyDays <= 0) return emptyList()
        val byDay = waterings.groupBy { it.day }
        val result = mutableListOf<SavedHours>()
        var lastDone = from
        var balance = 0f
        var day = from.plusDays(1)
        while (day <= until) {
            val since = ChronoUnit.DAYS.between(lastDone, day).toInt()
            val today = byDay[day]
            val saved = when {
                today != null -> {
                    val usual = usualHours * minOf(1f, since.toFloat() / everyDays)
                    val actual = today.sumOf { (it.hours ?: usualHours).toDouble() }.toFloat()
                    maxOf(usual - actual, -balance)
                }
                since >= everyDays && advice[day] in SKIPS -> usualHours
                else -> null
            }
            if (saved != null) {
                lastDone = day
                balance += saved
                if (saved != 0f) result += SavedHours(day, saved)
            }
            day = day.plusDays(1)
        }
        return result
    }

    /** water = hours × flow; energy = HP × 0.746 × hours; money = kWh × the farmer's own tariff. */
    fun worth(hours: Float, farm: FarmSettings): Savings {
        val kwh = farm.pumpHp?.let { it * KW_PER_HP * hours }
        return Savings(hours, farm.flowLitresPerHour?.times(hours), kwh, farm.tariffRsPerKwh?.let { kwh?.times(it) })
    }

    /** Hours per month, never below zero: a month in which an earlier saving was used up shows 0. */
    fun byMonth(entries: List<SavedHours>, last: YearMonth, months: Int): List<Pair<YearMonth, Float>> =
        (months - 1 downTo 0).map { ago ->
            val month = last.minusMonths(ago.toLong())
            month to entries.filter { YearMonth.from(it.day) == month }.sumOf { it.hours.toDouble() }.toFloat().coerceAtLeast(0f)
        }
}
