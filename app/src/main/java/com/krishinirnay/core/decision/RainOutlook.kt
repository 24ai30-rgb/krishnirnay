package com.krishinirnay.core.decision

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A coarse rain signal [DecisionEngine] can reason about, deliberately smaller than
 * the full `WeatherState` model — the pure decision layer stays free of network/DTO
 * imports, matching [DecisionInput]'s existing shape. Derived from `WeatherRepository`'s
 * current state via [toRainOutlook] — see
 * [com.krishinirnay.core.data.composite.FieldDecisionResolver], the one place that
 * actually calls it in the live app flow.
 */
enum class RainOutlook {
    RAIN_EXPECTED_SOON,
    DRY,
    UNKNOWN,
}

/** A forecast kept from an earlier day says nothing about the next hours. */
private const val FORECAST_USABLE_HOURS = 24L

/** True when this forecast may still be used for "what happens next". */
fun WeatherState.forecastIsUsable(now: Instant = Instant.now()): Boolean =
    status != DataSourceStatus.UNAVAILABLE && status != DataSourceStatus.LOADING && status != DataSourceStatus.NO_DATA &&
        (fetchedAt == null || fetchedAt.plus(FORECAST_USABLE_HOURS, ChronoUnit.HOURS) > now)

/** Thunderstorm now or in the next 24 hours. Never true when there is no usable forecast. */
fun WeatherState.stormExpected(now: Instant = Instant.now()): Boolean = forecastIsUsable(now) &&
    (condition == WeatherCondition.STORM || nextHours.any { it.storm } || daily.firstOrNull()?.condition == WeatherCondition.STORM)

/**
 * [RainOutlook.UNKNOWN] whenever there is no forecast, or only one kept from an earlier day —
 * never a guessed forecast. Mock Mode's fully-populated synthetic forecast is
 * intentionally allowed to drive this (exactly like every other DecisionEngine input in
 * Mock Mode), so the whole pipeline — including rain-aware logic — stays demoable
 * without a real weather provider configured.
 */
fun WeatherState.toRainOutlook(now: Instant = Instant.now()): RainOutlook = when {
    !forecastIsUsable(now) -> RainOutlook.UNKNOWN
    rainChancePct >= DecisionRules.RAIN_EXPECTED_SOON_AT_OR_ABOVE_PCT -> RainOutlook.RAIN_EXPECTED_SOON
    else -> RainOutlook.DRY
}
