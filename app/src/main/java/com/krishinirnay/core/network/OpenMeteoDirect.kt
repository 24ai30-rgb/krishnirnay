package com.krishinirnay.core.network

import com.krishinirnay.core.network.dto.DailyForecastDto
import com.krishinirnay.core.network.dto.HourForecastDto
import com.krishinirnay.core.network.dto.PastDayDto
import com.krishinirnay.core.network.dto.WeatherResponseDto
import java.io.IOException
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Response

/**
 * Weather without the KrishiNirnay server: Open-Meteo (free, no key), asked by the phone itself. The same questions
 * and the same reading of the answer as `server/app/services/open_meteo.py`; change both together. The place is
 * rounded to 2 decimals (about 1 km) before it leaves the phone, and nothing else about the farmer is sent.
 */
@Singleton
class OpenMeteoDirect internal constructor(private val get: (HttpUrl) -> String) : WeatherApiService {

    // Its own client on purpose: the app's client would send the server key along and turn the address to the laptop.
    @Inject
    constructor() : this(OkHttpClient()::read)

    override suspend fun getWeather(state: String, district: String?, latitude: Double?, longitude: Double?): Response<WeatherResponseDto> =
        withContext(Dispatchers.IO) {
            val place = if (latitude != null && longitude != null) {
                Place(latitude, longitude, listOf(district, state).filter { !it.isNullOrBlank() }.joinToString().ifEmpty { "$latitude, $longitude" })
            } else {
                locate(state, district)
            }
            Response.success(read(json(forecastUrl(place)), place))
        }

    internal class Place(val latitude: Double, val longitude: Double, val label: String)

    private fun json(url: HttpUrl): JsonObject = try {
        Json.parseToJsonElement(get(url)).jsonObject
    } catch (e: IllegalArgumentException) { // not JSON, e.g. the login page of a public Wi-Fi
        throw IOException("unreadable weather answer", e)
    }

    /** The farmer's district, or their state when the district is not found inside it. */
    private fun locate(state: String, district: String?): Place {
        val wanted = state.trim().lowercase()
        for (name in listOfNotNull(district?.trim(), state.trim()).filter { it.isNotEmpty() }) {
            val url = "https://geocoding-api.open-meteo.com/v1/search?count=10&countryCode=IN&language=en".toHttpUrl().newBuilder()
                .addQueryParameter("name", name).build()
            val found = json(url)["results"]?.jsonArray.orEmpty().map { it.jsonObject }
                .firstOrNull { p -> wanted.isEmpty() || p.text("admin1")?.lowercase() == wanted || p.text("name")?.lowercase() == wanted } ?: continue
            return Place(
                found.number("latitude")!!, found.number("longitude")!!,
                listOfNotNull(found.text("name"), found.text("admin1")).joinToString(),
            )
        }
        throw IOException("no such place")
    }

    internal companion object {
        private const val PAST_DAYS = 30
        private val COMPASS = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

        private fun JsonObject.text(key: String) = get(key)?.jsonPrimitive?.contentOrNull
        private fun JsonObject.number(key: String) = get(key)?.jsonPrimitive?.doubleOrNull
        private fun JsonObject.float(key: String) = get(key)?.jsonPrimitive?.floatOrNull
        private fun JsonObject.row(key: String) = getValue(key).jsonArray.map { it.jsonPrimitive }

        fun forecastUrl(place: Place): HttpUrl = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", rounded(place.latitude).toString())
            .addQueryParameter("longitude", rounded(place.longitude).toString())
            .addQueryParameter(
                "current",
                "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,cloud_cover,pressure_msl," +
                    "wind_speed_10m,wind_direction_10m",
            )
            .addQueryParameter("hourly", "relative_humidity_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max")
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("past_days", "$PAST_DAYS").addQueryParameter("forecast_days", "7")
            .addQueryParameter("forecast_hours", "24").addQueryParameter("past_hours", "0")
            .build()

        private fun rounded(degrees: Double) = (degrees * 100).roundToInt() / 100.0

        /** WMO weather codes as listed on https://open-meteo.com/en/docs. */
        fun conditionOf(code: Int): String = when (code) {
            0 -> "SUNNY"
            1, 2 -> "PARTLY_CLOUDY"
            95, 96, 99 -> "STORM"
            in 51..86 -> "RAIN"
            else -> "CLOUDY"
        }

        fun read(raw: JsonObject, place: Place): WeatherResponseDto = try {
            val now = raw.getValue("current").jsonObject
            val daily = raw.getValue("daily").jsonObject
            val hourly = raw.getValue("hourly").jsonObject
            val today = LocalDate.parse(now.text("time")!!.take(10))

            val highs = daily.row("temperature_2m_max")
            val lows = daily.row("temperature_2m_min")
            val rains = daily.row("precipitation_sum")
            val codes = daily.row("weather_code")
            val chances = daily.row("precipitation_probability_max")
            val recent = mutableListOf<PastDayDto>()
            val upcoming = mutableListOf<DailyForecastDto>()
            daily.row("time").forEachIndexed { i, text ->
                val day = LocalDate.parse(text.content)
                val high = highs[i].floatOrNull ?: return@forEachIndexed // a gap stays a gap
                val low = lows[i].floatOrNull ?: return@forEachIndexed
                val rain = rains[i].floatOrNull ?: return@forEachIndexed
                if (day < today) {
                    recent += PastDayDto(text.content, high, low, rain)
                } else {
                    val label = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    upcoming += DailyForecastDto(label, conditionOf(codes[i].intOrNull ?: 3), high, low, chances[i].intOrNull, rain)
                }
            }

            val winds = hourly.row("wind_speed_10m")
            val humidities = hourly.row("relative_humidity_2m")
            val hourCodes = hourly.row("weather_code")
            val hourChances = hourly.row("precipitation_probability")
            val hourRains = hourly.row("precipitation")
            val hours = hourly.row("time").mapIndexedNotNull { i, time ->
                HourForecastDto(
                    time.content, winds[i].floatOrNull ?: return@mapIndexedNotNull null, humidities[i].floatOrNull ?: return@mapIndexedNotNull null,
                    hourChances[i].intOrNull, hourRains[i].floatOrNull,
                    storm = conditionOf(hourCodes[i].intOrNull ?: return@mapIndexedNotNull null) == "STORM",
                )
            }

            val code = now.float("weather_code")!!.toInt()
            WeatherResponseDto(
                location_label = place.label,
                current_temp_c = now.float("temperature_2m")!!,
                feelslike_c = now.float("apparent_temperature"),
                condition = conditionOf(code),
                condition_code = code,
                wind_kph = now.float("wind_speed_10m")!!,
                wind_direction = now.number("wind_direction_10m")?.let { COMPASS[Math.rint(it / 22.5).toInt() % 16] },
                humidity_pct = now.float("relative_humidity_2m")!!,
                cloud_pct = now.float("cloud_cover")?.toInt(),
                pressure_mb = now.float("pressure_msl"),
                rain_chance_pct = (upcoming.firstOrNull()?.rain_chance_pct ?: 0).toFloat(),
                rainfall_mm = now.float("precipitation"),
                daily = upcoming,
                source = "open-meteo.com",
                recent_days = recent,
                next_hours = hours,
                latitude = rounded(place.latitude),
            )
        } catch (e: RuntimeException) { // a field is missing or has another shape
            throw IOException("unreadable weather answer", e)
        }
    }
}

private fun OkHttpClient.read(url: HttpUrl): String = newCall(Request.Builder().url(url).build()).execute().use { answer ->
    if (!answer.isSuccessful) throw IOException("weather HTTP ${answer.code}")
    answer.body!!.string()
}
