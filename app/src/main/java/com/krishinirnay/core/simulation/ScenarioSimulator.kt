package com.krishinirnay.core.simulation

import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.DecisionRules
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.region.DefaultRuleSet
import com.krishinirnay.core.decision.region.RegionCropRuleSet

/** The inputs a farmer can change in a what-if scenario. Everything else comes from the real baseline. */
data class ScenarioInputs(
    val soilMoisturePct: Float,
    // null = the device has no air sensor (soil-only ESP32); never filled with a guess.
    val temperatureC: Float?,
    val humidityPct: Float?,
    val rainOutlook: RainOutlook,
)

/** What the farmer would do under the hypothetical conditions. */
enum class ScenarioAction {
    /** Do nothing — conditions are exactly the scenario inputs. */
    WAIT,

    /** Irrigate now — soil moisture is replaced by [ScenarioPolicy] / the farmer's assumed post-irrigation level. */
    IRRIGATE_NOW,
}

enum class ScenarioPreset { CURRENT, HOT_AND_DRY, RAIN_EXPECTED, LOW_SOIL_MOISTURE, CUSTOM }

/** Facts we could not (fully) account for. Shown next to every result so it is never read as a certain forecast. */
enum class ScenarioCaveat {
    WEATHER_UNAVAILABLE,
    NO_DISEASE_SCAN,
    NO_PEST_SCAN,
    BASELINE_NOT_LIVE,
    DEVICE_OFFLINE,
    IRRIGATION_EFFECT_ASSUMED,
}

/** The real field context a scenario starts from — a plain snapshot, so simulating can never touch repository state. */
data class ScenarioBaseline(
    val sensors: SensorReading,
    val rainOutlook: RainOutlook,
    val cropStage: String?,
    val diseaseResult: DiseaseResult?,
    val pestResult: PestResult?,
    val deviceOnline: Boolean,
    val baselineIsLive: Boolean,
    val ruleSet: RegionCropRuleSet = DefaultRuleSet,
) {
    fun toInputs() = ScenarioInputs(
        soilMoisturePct = sensors.soilMoisturePct,
        temperatureC = sensors.temperatureC,
        humidityPct = sensors.humidityPct,
        rainOutlook = rainOutlook,
    )
}

/**
 * A rule-based scenario estimate. This is NOT an ML prediction, and carries no probability, yield, water-saving
 * or money figure — only what [DecisionEngine] says for the hypothetical inputs.
 */
data class ScenarioResult(
    val action: ScenarioAction,
    val inputs: ScenarioInputs,
    val decision: DecisionOutput,
    val changedFields: Set<ScenarioField>,
    val caveats: Set<ScenarioCaveat>,
)

enum class ScenarioField { SOIL_MOISTURE, TEMPERATURE, HUMIDITY, RAIN }

/** Centralised, validated ranges and assumptions for scenario inputs. Thresholds themselves stay in [DecisionRules]/rule sets. */
object ScenarioPolicy {
    const val MOISTURE_MIN = 0f
    const val MOISTURE_MAX = 100f
    const val TEMPERATURE_MIN = 0f
    const val TEMPERATURE_MAX = 55f
    const val HUMIDITY_MIN = 0f
    const val HUMIDITY_MAX = 100f

    fun isValid(inputs: ScenarioInputs): Boolean =
        inputs.soilMoisturePct.isFinite() && inputs.soilMoisturePct in MOISTURE_MIN..MOISTURE_MAX &&
            inputs.temperatureC.isMissingOrIn(TEMPERATURE_MIN..TEMPERATURE_MAX) &&
            inputs.humidityPct.isMissingOrIn(HUMIDITY_MIN..HUMIDITY_MAX)

    // A missing air reading is valid (it stays unknown); a present one must be a real, in-range number.
    private fun Float?.isMissingOrIn(range: ClosedFloatingPointRange<Float>) = this == null || (isFinite() && this in range)

    /**
     * Default "after irrigation" soil moisture: the rule set's own MEDIUM boundary, i.e. the lowest level the
     * existing rules already treat as no water stress. It is an ASSUMPTION (the app has no soil-water model), so the
     * farmer can change it and the result is caveated with [ScenarioCaveat.IRRIGATION_EFFECT_ASSUMED].
     */
    fun defaultPostIrrigationMoisture(ruleSet: RegionCropRuleSet): Float = ruleSet.soilMoistureMediumRiskBelowPct

    /** Presets only produce [ScenarioInputs]; they never touch real sensor data. Rain presets need real weather. */
    fun preset(preset: ScenarioPreset, baseline: ScenarioBaseline): ScenarioInputs? {
        val current = baseline.toInputs()
        return when (preset) {
            ScenarioPreset.CURRENT, ScenarioPreset.CUSTOM -> current
            ScenarioPreset.HOT_AND_DRY -> current.copy(
                // "Hot" is what this preset means, so an unmeasured temperature becomes the hot threshold here.
                temperatureC = maxOf(current.temperatureC ?: DecisionRules.TEMPERATURE_HIGH_RISK_AT_OR_ABOVE_C, DecisionRules.TEMPERATURE_HIGH_RISK_AT_OR_ABOVE_C),
                soilMoisturePct = minOf(current.soilMoisturePct, (baseline.ruleSet.soilMoistureHighRiskBelowPct - 1f).coerceAtLeast(MOISTURE_MIN)),
            )
            ScenarioPreset.LOW_SOIL_MOISTURE -> current.copy(
                soilMoisturePct = minOf(current.soilMoisturePct, (baseline.ruleSet.soilMoistureHighRiskBelowPct - 1f).coerceAtLeast(MOISTURE_MIN)),
            )
            ScenarioPreset.RAIN_EXPECTED ->
                if (baseline.rainOutlook == RainOutlook.UNKNOWN) null else current.copy(rainOutlook = RainOutlook.RAIN_EXPECTED_SOON)
        }
    }
}

object ScenarioSimulator {

    /**
     * Pure and isolated: builds a fresh [DecisionInput] from [baseline] + [inputs] and runs the one real
     * [DecisionEngine]. Returns null for invalid [inputs]. Nothing here reads or writes any repository.
     *
     * [postIrrigationMoisturePct] is only used for [ScenarioAction.IRRIGATE_NOW].
     */
    fun simulate(
        baseline: ScenarioBaseline,
        inputs: ScenarioInputs,
        action: ScenarioAction,
        postIrrigationMoisturePct: Float = ScenarioPolicy.defaultPostIrrigationMoisture(baseline.ruleSet),
    ): ScenarioResult? {
        if (!ScenarioPolicy.isValid(inputs)) return null
        if (action == ScenarioAction.IRRIGATE_NOW && !postIrrigationMoisturePct.isFinite()) return null

        val effective = if (action == ScenarioAction.IRRIGATE_NOW) {
            // Irrigation can only add water here; never lower an already-wetter scenario.
            inputs.copy(
                soilMoisturePct = maxOf(inputs.soilMoisturePct, postIrrigationMoisturePct.coerceIn(ScenarioPolicy.MOISTURE_MIN, ScenarioPolicy.MOISTURE_MAX)),
            )
        } else {
            inputs
        }

        val decision = DecisionEngine.evaluate(
            input = DecisionInput(
                sensors = baseline.sensors.copy(
                    soilMoisturePct = effective.soilMoisturePct,
                    temperatureC = effective.temperatureC,
                    humidityPct = effective.humidityPct,
                ),
                // Real decisions run with no ML model output, so the baseline and the scenario are comparable.
                modelOutput = null,
                diseaseResult = baseline.diseaseResult,
                deviceOnline = baseline.deviceOnline,
                pestResult = baseline.pestResult,
                rainOutlook = effective.rainOutlook,
                cropStage = baseline.cropStage,
            ),
            ruleSet = baseline.ruleSet,
        )

        return ScenarioResult(
            action = action,
            inputs = effective,
            decision = decision,
            changedFields = changedFields(baseline.toInputs(), effective),
            caveats = caveats(baseline, action),
        )
    }

    fun changedFields(from: ScenarioInputs, to: ScenarioInputs): Set<ScenarioField> = buildSet {
        if (from.soilMoisturePct != to.soilMoisturePct) add(ScenarioField.SOIL_MOISTURE)
        if (from.temperatureC != to.temperatureC) add(ScenarioField.TEMPERATURE)
        if (from.humidityPct != to.humidityPct) add(ScenarioField.HUMIDITY)
        if (from.rainOutlook != to.rainOutlook) add(ScenarioField.RAIN)
    }

    private fun caveats(baseline: ScenarioBaseline, action: ScenarioAction): Set<ScenarioCaveat> = buildSet {
        if (baseline.rainOutlook == RainOutlook.UNKNOWN) add(ScenarioCaveat.WEATHER_UNAVAILABLE)
        if (baseline.diseaseResult == null) add(ScenarioCaveat.NO_DISEASE_SCAN)
        if (baseline.pestResult == null) add(ScenarioCaveat.NO_PEST_SCAN)
        if (!baseline.baselineIsLive) add(ScenarioCaveat.BASELINE_NOT_LIVE)
        if (!baseline.deviceOnline) add(ScenarioCaveat.DEVICE_OFFLINE)
        if (action == ScenarioAction.IRRIGATE_NOW) add(ScenarioCaveat.IRRIGATION_EFFECT_ASSUMED)
    }
}
