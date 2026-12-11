package com.krishinirnay.core.data.model

import com.krishinirnay.core.waterbalance.PastDay
import java.time.Instant
import java.time.LocalDateTime

/** One day (or today) of forecast — condition is a coarse enum so the UI can pick one icon per value. */
enum class WeatherCondition {
    SUNNY,
    PARTLY_CLOUDY,
    CLOUDY,
    RAIN,
    STORM,
}

data class DayForecast(
    val dayLabel: String,
    val condition: WeatherCondition,
    val highC: Int,
    val lowC: Int,
    val rainChancePct: Int? = null,
    val rainfallMm: Float? = null,
)

/** One coming hour, for the spray window and the storm warning. [time] is the farm's local time. */
data class HourForecast(
    val time: LocalDateTime,
    val windKph: Float,
    val humidityPct: Float,
    val rainChancePct: Int?,
    val rainMm: Float?,
    val storm: Boolean,
)

/**
 * See [com.krishinirnay.core.data.repository.WeatherRepository] for how this is
 * sourced (Mock Mode's static demo forecast, or a Live-Mode call to the server's
 * `/v1/weather`, which itself is honestly UNAVAILABLE until a real provider is
 * configured — never fabricated). [status] must always be checked before treating
 * these numbers as fresh.
 */
data class WeatherState(
    val locationLabel: String,
    val currentTempC: Int,
    val feelsLikeC: Int? = null,
    val condition: WeatherCondition,
    val conditionIconUrl: String? = null,
    val windKph: Int,
    val windDirection: String? = null,
    val humidityPct: Int,
    val cloudPct: Int? = null,
    val pressureMb: Float? = null,
    val visibilityKm: Float? = null,
    val uvIndex: Float? = null,
    val rainChancePct: Int,
    val rainInHoursLabel: String,
    val daily: List<DayForecast>,
    val rainfallMm: Float? = null,
    val status: DataSourceStatus = DataSourceStatus.MOCK,
    /** The last finished days, oldest first — what the no-sensor water balance runs on. */
    val recentDays: List<PastDay> = emptyList(),
    val nextHours: List<HourForecast> = emptyList(),
    val latitude: Double? = null,
    /** Who measured or forecast this, shown to the farmer (e.g. "open-meteo.com"). */
    val source: String? = null,
    /** When this was fetched; null for readings saved by older app versions and for the demo. */
    val fetchedAt: Instant? = null,
)
