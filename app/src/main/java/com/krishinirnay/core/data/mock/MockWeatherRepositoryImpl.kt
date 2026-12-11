package com.krishinirnay.core.data.mock

import com.krishinirnay.core.data.model.DayForecast
import com.krishinirnay.core.data.model.HourForecast
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.waterbalance.PastDay
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Static demo forecast — no real weather API is wired up in Phase 1. */
@Singleton
class MockWeatherRepositoryImpl @Inject constructor() : WeatherRepository {

    private val calm = WeatherState(
        locationLabel = "Kolhapur, Maharashtra",
        currentTempC = 29,
        condition = WeatherCondition.PARTLY_CLOUDY,
        windKph = 8, // the same as in demoHours
        humidityPct = 67,
        rainChancePct = 18,
        rainInHoursLabel = "48",
        daily = listOf(
            DayForecast("Wed", WeatherCondition.PARTLY_CLOUDY, highC = 30, lowC = 24),
            DayForecast("Thu", WeatherCondition.CLOUDY, highC = 29, lowC = 24),
            DayForecast("Fri", WeatherCondition.RAIN, highC = 31, lowC = 24),
            DayForecast("Sat", WeatherCondition.RAIN, highC = 28, lowC = 23),
            DayForecast("Sun", WeatherCondition.PARTLY_CLOUDY, highC = 30, lowC = 24),
            DayForecast("Mon", WeatherCondition.SUNNY, highC = 32, lowC = 25),
            DayForecast("Tue", WeatherCondition.SUNNY, highC = 33, lowC = 25),
        ),
        recentDays = demoPastDays(LocalDate.now()),
        nextHours = demoHours(LocalDateTime.now()),
        latitude = 16.7, // Kolhapur
        source = "demo",
    )
    private val _weather = MutableStateFlow(calm)
    override val weather: StateFlow<WeatherState> = _weather.asStateFlow()

    override suspend fun refresh() = Unit

    /** Simulation screen: a thunderstorm with heavy rain, and back to the normal demo weather. */
    fun setStorm(on: Boolean) = _weather.update {
        if (on) calm.copy(
            condition = WeatherCondition.STORM, windKph = 38, humidityPct = 94, rainChancePct = 95, rainInHoursLabel = "0", rainfallMm = 82f,
            daily = listOf(calm.daily.first().copy(condition = WeatherCondition.STORM)) + calm.daily.drop(1),
            nextHours = calm.nextHours.mapIndexed { i, h -> if (i < STORM_HOURS) h.copy(windKph = 38f, humidityPct = 94f, rainChancePct = 95, rainMm = 12f, storm = true) else h },
        ) else calm
    }
}

/** Three days of heavy rain, then nine dry ones — enough for the no-sensor estimate to show something. Demo data. */
private fun demoPastDays(today: LocalDate): List<PastDay> = (30L downTo 1L).map { ago ->
    PastDay(today.minusDays(ago), highC = 31f, lowC = 22f, rainMm = if (ago in 10L..12L) 60f else 0f)
}

private const val STORM_HOURS = 4

private fun demoHours(now: LocalDateTime): List<HourForecast> = (0L..23L).map { i ->
    HourForecast(now.withMinute(0).withSecond(0).withNano(0).plusHours(i), windKph = 8f, humidityPct = 60f, rainChancePct = 10, rainMm = 0f, storm = false)
}
