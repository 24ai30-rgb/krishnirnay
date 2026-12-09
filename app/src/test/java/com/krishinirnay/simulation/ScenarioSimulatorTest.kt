package com.krishinirnay.simulation

import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.decision.region.DefaultRuleSet
import com.krishinirnay.core.simulation.ScenarioAction
import com.krishinirnay.core.simulation.ScenarioBaseline
import com.krishinirnay.core.simulation.ScenarioCaveat
import com.krishinirnay.core.simulation.ScenarioField
import com.krishinirnay.core.simulation.ScenarioPolicy
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioSimulator
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScenarioSimulatorTest {

    private fun baseline(
        moisture: Float = 55f,
        temp: Float = 26f,
        humidity: Float = 50f,
        rain: RainOutlook = RainOutlook.DRY,
        disease: DiseaseResult? = null,
    ) = ScenarioBaseline(
        sensors = SensorReading(moisture, temp, humidity, timestamp = Instant.EPOCH),
        rainOutlook = rain,
        cropStage = null,
        diseaseResult = disease,
        pestResult = null,
        deviceOnline = true,
        baselineIsLive = true,
    )

    @Test
    fun `unchanged scenario gives exactly the engine decision for the baseline inputs`() {
        val b = baseline(moisture = 30f, temp = 35f)
        val direct = DecisionEngine.evaluate(
            DecisionInput(
                sensors = b.sensors, modelOutput = null, diseaseResult = null, deviceOnline = true,
                pestResult = null, rainOutlook = RainOutlook.DRY, cropStage = null,
            ),
            DefaultRuleSet,
        )

        val result = ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.WAIT)!!

        assertEquals(direct, result.decision)
        assertTrue(result.changedFields.isEmpty())
    }

    @Test
    fun `drier soil raises water stress risk through the existing rules`() {
        val b = baseline(moisture = 60f)
        val dry = ScenarioSimulator.simulate(b, b.toInputs().copy(soilMoisturePct = 10f), ScenarioAction.WAIT)!!

        assertEquals(RiskLevel.LOW, ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.WAIT)!!.decision.waterStressRisk)
        assertEquals(RiskLevel.HIGH, dry.decision.waterStressRisk)
        assertEquals(RecommendationOutcome.IrrigateWaterHigh, dry.decision.recommendation)
        assertEquals(setOf(ScenarioField.SOIL_MOISTURE), dry.changedFields)
    }

    @Test
    fun `rain plus high humidity escalates an existing disease scan only`() {
        val disease = DiseaseResult("x", "Early blight", 0.9f, RiskLevel.MEDIUM, "v1", Instant.EPOCH)
        val b = baseline(humidity = 80f, disease = disease)

        val dry = ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.WAIT)!!
        val rainy = ScenarioSimulator.simulate(b, b.toInputs().copy(rainOutlook = RainOutlook.RAIN_EXPECTED_SOON), ScenarioAction.WAIT)!!

        assertEquals(RiskLevel.MEDIUM, dry.decision.cropHealthRisk)
        assertEquals(RiskLevel.HIGH, rainy.decision.cropHealthRisk)
        assertTrue("DISEASE_ESCALATED_HUMID_RAIN" in rainy.decision.triggeredRules)
    }

    @Test
    fun `irrigating adds water but never lowers an already wetter scenario`() {
        val b = baseline(moisture = 10f)
        val irrigated = ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.IRRIGATE_NOW)!!
        assertEquals(ScenarioPolicy.defaultPostIrrigationMoisture(DefaultRuleSet), irrigated.inputs.soilMoisturePct, 0.001f)
        assertEquals(RiskLevel.LOW, irrigated.decision.waterStressRisk)

        val wet = ScenarioSimulator.simulate(b, b.toInputs().copy(soilMoisturePct = 90f), ScenarioAction.IRRIGATE_NOW)!!
        assertEquals(90f, wet.inputs.soilMoisturePct, 0.001f)
    }

    @Test
    fun `invalid inputs are rejected rather than simulated`() {
        val b = baseline()
        assertNull(ScenarioSimulator.simulate(b, b.toInputs().copy(soilMoisturePct = 140f), ScenarioAction.WAIT))
        assertNull(ScenarioSimulator.simulate(b, b.toInputs().copy(temperatureC = Float.NaN), ScenarioAction.WAIT))
        assertNull(ScenarioSimulator.simulate(b, b.toInputs().copy(humidityPct = -1f), ScenarioAction.WAIT))
        assertNull(ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.IRRIGATE_NOW, postIrrigationMoisturePct = Float.NaN))
    }

    @Test
    fun `simulating never changes the baseline snapshot`() {
        val b = baseline(moisture = 25f)
        val before = b.copy()

        ScenarioSimulator.simulate(b, b.toInputs().copy(soilMoisturePct = 5f, temperatureC = 45f), ScenarioAction.WAIT)
        ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.IRRIGATE_NOW)

        assertEquals(before, b)
    }

    @Test
    fun `missing information is reported as a caveat and never treated as zero risk`() {
        val b = baseline(rain = RainOutlook.UNKNOWN)
        val r = ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.IRRIGATE_NOW)!!

        assertTrue(ScenarioCaveat.WEATHER_UNAVAILABLE in r.caveats)
        assertTrue(ScenarioCaveat.NO_DISEASE_SCAN in r.caveats)
        assertTrue(ScenarioCaveat.NO_PEST_SCAN in r.caveats)
        assertTrue(ScenarioCaveat.IRRIGATION_EFFECT_ASSUMED in r.caveats)
        assertEquals(RiskLevel.UNKNOWN, r.decision.cropHealthRisk)
        assertEquals(RiskLevel.UNKNOWN, r.decision.pestRisk)
    }

    @Test
    fun `presets only produce inputs and the rain preset needs real weather`() {
        val withWeather = baseline()
        val noWeather = baseline(rain = RainOutlook.UNKNOWN)

        val hotDry = ScenarioPolicy.preset(ScenarioPreset.HOT_AND_DRY, withWeather)!!
        assertTrue(hotDry.temperatureC!! >= 38f)
        assertTrue(hotDry.soilMoisturePct < DefaultRuleSet.soilMoistureHighRiskBelowPct)
        assertEquals(RainOutlook.RAIN_EXPECTED_SOON, ScenarioPolicy.preset(ScenarioPreset.RAIN_EXPECTED, withWeather)!!.rainOutlook)
        assertNull(ScenarioPolicy.preset(ScenarioPreset.RAIN_EXPECTED, noWeather))
        assertEquals(withWeather.toInputs(), ScenarioPolicy.preset(ScenarioPreset.CURRENT, withWeather))
        assertNotNull(ScenarioPolicy.preset(ScenarioPreset.LOW_SOIL_MOISTURE, noWeather))
        assertEquals(55f, withWeather.sensors.soilMoisturePct, 0f) // the real baseline is untouched
    }
}
