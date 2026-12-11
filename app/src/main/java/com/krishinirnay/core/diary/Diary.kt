package com.krishinirnay.core.diary

import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.decision.DecisionRules
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.decision.forecastIsUsable
import com.krishinirnay.core.pump.PumpRun
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

enum class DiaryKind { DECISION, WATERING, SPRAY, FERTILIZER, LEAF, PEST, DAMAGE, SENSOR, WEATHER, SOIL_CARD, NOTE }

/** One thing that happened on the farm. Holds facts, not sentences: the words are chosen on screen (DiaryText.kt). */
@Serializable
data class DiaryEntry(
    /** Says what it is about, so the same event is never noted twice. */
    val id: String,
    val atMillis: Long,
    val kind: DiaryKind,
    /** Recommendation, disease or pest label, weather event, photo step or pump stop reason. */
    val code: String = "",
    /** The farmer's own words. */
    val note: String = "",
    /** File name in the app's `diary` folder. */
    val photo: String? = null,
    /** Where the phone was when the photo was taken. Null = not known; never the farm's typed place. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val hours: Float? = null,
    val litres: Float? = null,
    val moisturePct: Float? = null,
    val temperatureC: Float? = null,
    val humidityPct: Float? = null,
    val rainMm: Float? = null,
    /** How sure the photo check was, 0 to 1. */
    val sure: Float? = null,
    val demo: Boolean = false,
) {
    /** Typed in by the farmer, so the farmer may remove it again. Everything else stays: the diary is meant as proof. */
    val isOwn get() = kind == DiaryKind.SPRAY || kind == DiaryKind.FERTILIZER || kind == DiaryKind.NOTE
}

/** What goes into the diary, and when. Pure. */
object Diary {
    // ponytail: one JSON list in DataStore, rewritten on every change; move to Room if a season ever needs more than this.
    const val MAX_ENTRIES = 500

    const val STORM = "STORM"
    const val HEAVY_RAIN = "HEAVY_RAIN"

    /** The decision and one sensor snapshot a day. Estimated or missing moisture is not a measurement and stays out. */
    fun of(state: FieldState): List<DiaryEntry> {
        val demo = state.dataSource == AppMode.MOCK
        val at = state.sensors.timestamp
        val decision = state.decision.takeIf { it.decisionId.isNotBlank() && it.recommendation != RecommendationOutcome.NotEnoughData }?.let {
            DiaryEntry(key(demo, "decision:${it.decisionId}"), at.toEpochMilli(), DiaryKind.DECISION, code = it.recommendation.toString(), demo = demo)
        }
        val measured = state.deviceStatus.isOnline && state.sensors.moistureSource == MoistureSource.SENSOR
        val snapshot = if (!measured) null else DiaryEntry(
            key(demo, "sensor:${at.day().toEpochDay()}"), at.toEpochMilli(), DiaryKind.SENSOR,
            moisturePct = state.sensors.soilMoisturePct, temperatureC = state.sensors.temperatureC, humidityPct = state.sensors.humidityPct, demo = demo,
        )
        return listOfNotNull(decision, snapshot)
    }

    /** A storm that is there now, and finished days with heavy rain. Forecasts are not events. */
    fun of(weather: WeatherState, demo: Boolean, now: Instant): List<DiaryEntry> {
        if (!weather.forecastIsUsable(now)) return emptyList()
        val storm = if (weather.condition != WeatherCondition.STORM) null else {
            DiaryEntry(key(demo, "$STORM:${now.day().toEpochDay()}"), now.toEpochMilli(), DiaryKind.WEATHER, code = STORM, demo = demo)
        }
        val heavyRain = weather.recentDays.filter { it.rainMm >= DecisionRules.HEAVY_RAIN_MM_PER_DAY }.map {
            val noon = it.date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            DiaryEntry(key(demo, "$HEAVY_RAIN:${it.date.toEpochDay()}"), noon, DiaryKind.WEATHER, code = HEAVY_RAIN, rainMm = it.rainMm, demo = demo)
        }
        return listOfNotNull(storm) + heavyRain
    }

    /** [new] entries whose id is already there are ignored. When full, the oldest go first; photos of damage stay longest. */
    fun add(entries: List<DiaryEntry>, new: List<DiaryEntry>): List<DiaryEntry> {
        val known = entries.mapTo(HashSet()) { it.id }
        val all = entries + new.filter { known.add(it.id) }
        val tooMany = all.size - MAX_ENTRIES
        if (tooMany <= 0) return all
        val drop = all.sortedWith(compareBy({ it.kind == DiaryKind.DAMAGE }, { it.atMillis })).take(tooMany).mapTo(HashSet()) { it.id }
        return all.filterNot { it.id in drop }
    }

    /** Newest first. Waterings come from the pump log and the "I watered today" button, so they are stored only once. */
    fun timeline(entries: List<DiaryEntry>, runs: List<PumpRun>, waterings: List<WateringRecord>, demo: Boolean): List<DiaryEntry> {
        val litres = waterings.filter { it.demo == demo }.associate { it.atMillis to it.litres }
        val pumped = runs.filter { it.demo == demo && it.endMillis != null }.map {
            DiaryEntry("run:${it.startMillis}", it.startMillis, DiaryKind.WATERING, code = it.stopReason?.name.orEmpty(), hours = it.minutes!! / 60f, litres = litres[it.startMillis], demo = demo)
        }
        val byHand = waterings.filter { it.demo == demo && it.hours == null }.map {
            DiaryEntry("watering:${it.atMillis}", it.atMillis, DiaryKind.WATERING, litres = it.litres, demo = demo)
        }
        return (entries.filter { it.demo == demo } + pumped + byHand).sortedByDescending { it.atMillis }
    }

    private fun key(demo: Boolean, key: String) = if (demo) "demo:$key" else key
}

internal fun Instant.day(): LocalDate = atZone(ZoneId.systemDefault()).toLocalDate()
