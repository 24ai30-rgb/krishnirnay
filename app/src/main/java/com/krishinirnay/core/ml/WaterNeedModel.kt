package com.krishinirnay.core.ml

import android.content.Context
import com.krishinirnay.core.common.DispatcherProvider
import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.SensorReading
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the model says about water. The order is the model's own class numbers 0, 1, 2 — not a low-to-high scale. */
enum class WaterNeed { NO_WATER_NEEDED, NEEDS_WATER, BORDERLINE }

data class WaterOpinion(val need: WaterNeed, val confidence: Float)

/**
 * The on-device second opinion on watering (the server runs the same file and gives the same numbers).
 *
 * It learned from a rule-made practice table, not from real fields: below 25 °C it always says "no water", even for
 * bone-dry soil. So it is shown as an opinion and is never given to [com.krishinirnay.core.decision.DecisionEngine].
 */
@Singleton
class WaterNeedModel @Inject constructor(
    private val runner: OnnxModelRunner,
    @ApplicationContext private val context: Context,
    private val dispatcherProvider: DispatcherProvider,
) {
    private var facts: ModelFacts? = null

    /** Null when a value is missing or the model has never seen this crop, soil or stage. Never a guess. */
    suspend fun opinion(profile: FarmerProfile, sensors: SensorReading): WaterOpinion? {
        val facts = facts ?: withContext(dispatcherProvider.io) {
            runCatching {
                context.assets.open(FACTS_ASSET_PATH).use { JSON.decodeFromString<ModelFacts>(it.reader().readText()) }
            }.getOrNull()
        }?.also { facts = it } ?: return null
        val row = facts.row(
            crop = Crop.from(profile.primaryCrop)?.en.orEmpty(),
            soil = profile.soilType,
            stage = profile.seedlingStage,
            moisture = sensors.usableMoisturePct ?: return null,
            temperature = sensors.temperatureC ?: return null,
            humidity = sensors.humidityPct ?: return null,
        ) ?: return null
        val p = runner.run(row) ?: return null
        val best = p.indices.maxBy { p[it] }
        return WaterNeed.entries.getOrNull(best)?.let { WaterOpinion(it, p[best]) }
    }

    companion object {
        const val FACTS_ASSET_PATH = "models/risk_model.json"
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}

/** The part of `risk_model.json` the app needs: which crops, soils and stages the model knows, in its own order. */
@Serializable
data class ModelFacts(val version: String, val crops: List<String>, val soils: List<String>, val stages: List<String>) {

    /** Numbers first, then 1 or 0 for every known crop, soil and stage. Null if one of the three is not known. */
    fun row(crop: String, soil: String, stage: String, moisture: Float, temperature: Float, humidity: Float): FloatArray? {
        val flags = listOf(crops to crop, soils to soil, stages to stage).map { (known, value) ->
            val at = known.indexOfFirst { it.equals(value.trim(), ignoreCase = true) }
            if (at < 0) return null
            FloatArray(known.size) { if (it == at) 1f else 0f }
        }
        return flags.fold(floatArrayOf(moisture, temperature, humidity)) { row, part -> row + part }
    }
}
