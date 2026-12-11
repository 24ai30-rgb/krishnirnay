package com.krishinirnay.core.decision

import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max

enum class SprayStop { STORM, RAIN, WIND, HUMID }

/** [stops] empty = good time to spray. [windKph] is the stronger of now and the next hour. */
data class SprayAdvice(val stops: List<SprayStop>, val windKph: Int) {
    val good get() = stops.isEmpty()
}

/** "Good time to spray: yes or no", from the weather only. Pure; the limits are in [DecisionRules]. */
object SprayRules {
    /** Null = no usable forecast, so no answer. */
    fun check(weather: WeatherState, now: Instant = Instant.now(), maxHumidityPct: Float? = DecisionRules.SPRAY_MAX_HUMIDITY_PCT): SprayAdvice? {
        if (!weather.forecastIsUsable(now)) return null
        val thisHour = now.atZone(ZoneId.systemDefault()).toLocalDateTime().truncatedTo(ChronoUnit.HOURS)
        val ahead = weather.nextHours.filter { it.time >= thisHour && it.time <= thisHour.plusHours(DecisionRules.SPRAY_DRY_HOURS) }
        val wind = max(weather.windKph.toFloat(), ahead.take(2).maxOfOrNull { it.windKph } ?: 0f)
        val raining = weather.condition == WeatherCondition.RAIN || ahead.any { (it.rainMm ?: 0f) > 0f || (it.rainChancePct ?: 0) >= DecisionRules.RAIN_EXPECTED_SOON_AT_OR_ABOVE_PCT }
        return SprayAdvice(
            stops = listOfNotNull(
                SprayStop.STORM.takeIf { weather.stormExpected(now) },
                // Without an hourly forecast only the chance of rain for the day is known.
                SprayStop.RAIN.takeIf { raining || ahead.isEmpty() && weather.toRainOutlook(now) == RainOutlook.RAIN_EXPECTED_SOON },
                SprayStop.WIND.takeIf { wind > DecisionRules.SPRAY_MAX_WIND_KPH },
                SprayStop.HUMID.takeIf { maxHumidityPct != null && weather.humidityPct > maxHumidityPct },
            ),
            windKph = Math.round(wind),
        )
    }
}
