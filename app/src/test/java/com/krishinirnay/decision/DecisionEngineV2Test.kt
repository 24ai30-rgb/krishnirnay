package com.krishinirnay.decision

import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.DecisionRules
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.ReasonOutcome
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.decision.TimingOutcome
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules added with "rules-v2": rain, estimated soil water, broken sensors and the plain irrigation action. */
class DecisionEngineV2Test {
    private fun decide(
        moisture: Float = 60f,
        source: MoistureSource = MoistureSource.SENSOR,
        temp: Float? = 25f,
        rain: RainOutlook = RainOutlook.DRY,
        problems: List<SensorProblem> = emptyList(),
        storm: Boolean = false,
    ) = DecisionEngine.evaluate(
        DecisionInput(
            sensors = SensorReading(moisture, temp, 55f, timestamp = Instant.EPOCH, moistureSource = source),
            modelOutput = null, diseaseResult = null, deviceOnline = true,
            rainOutlook = rain, sensorProblems = problems, stormExpected = storm,
        ),
    )

    @Test
    fun `irrigation action table`() {
        val rain = RainOutlook.RAIN_EXPECTED_SOON
        listOf(
            Triple(19.9f, RainOutlook.DRY, IrrigationAction.IRRIGATE),
            Triple(19.9f, rain, IrrigationAction.IRRIGATE), // a critically dry crop never waits for a forecast
            Triple(20f, RainOutlook.DRY, IrrigationAction.PLAN),
            Triple(39.9f, RainOutlook.UNKNOWN, IrrigationAction.PLAN),
            Triple(20f, rain, IrrigationAction.SKIP_RAIN),
            Triple(40f, RainOutlook.DRY, IrrigationAction.SKIP),
            Triple(40f, rain, IrrigationAction.SKIP),
        ).forEach { (moisture, outlook, expected) ->
            assertEquals("$moisture $outlook", expected, decide(moisture = moisture, rain = outlook).irrigationAction)
        }
    }

    @Test
    fun `soon rain turns plan irrigation into an explicit skip`() {
        val d = decide(moisture = 30f, rain = RainOutlook.RAIN_EXPECTED_SOON)
        assertEquals(RecommendationOutcome.SkipIrrigationRain, d.recommendation)
        assertEquals(TimingOutcome.NoActionNeeded, d.timing)
        assertTrue(ReasonOutcome.RainExpectedSoon in d.reasons)
    }

    @Test
    fun `an estimate is used with lower confidence and named as one`() {
        val d = decide(moisture = 10f, source = MoistureSource.ESTIMATED)
        assertEquals(RiskLevel.HIGH, d.waterStressRisk)
        assertEquals(DecisionRules.ESTIMATED_MOISTURE_CONFIDENCE, d.confidence)
        assertTrue(d.confidence < decide(moisture = 10f).confidence)
        assertTrue(ReasonOutcome.EstimatedMoisture(10f, RiskLevel.HIGH) in d.reasons)
        assertTrue("WATER_STRESS_FROM_ESTIMATE_HIGH" in d.triggeredRules)
    }

    @Test
    fun `no usable moisture is unknown, never a number`() {
        val d = decide(moisture = 0f, source = MoistureSource.NONE)
        assertEquals(RiskLevel.UNKNOWN, d.waterStressRisk)
        assertEquals(IrrigationAction.UNKNOWN, d.irrigationAction)
        assertTrue(ReasonOutcome.MoistureNotKnown in d.reasons)
        assertFalse(d.reasons.any { it is ReasonOutcome.SoilMoisture })
        assertEquals(RecommendationOutcome.NotEnoughData, decide(moisture = 0f, source = MoistureSource.NONE, temp = null).recommendation)
    }

    @Test
    fun `a left out sensor is reported in reasons and rule ids`() {
        val problem = SensorProblem(SensorKind.SOIL_MOISTURE, SensorFault.STUCK)
        val d = decide(source = MoistureSource.NONE, problems = listOf(problem))
        assertTrue(ReasonOutcome.SensorNotTrusted(problem) in d.reasons)
        assertTrue("SENSOR_LEFT_OUT_SOIL_MOISTURE_STUCK" in d.triggeredRules)
    }

    @Test
    fun `enough water without a temperature never claims the heat is fine`() {
        assertEquals(RecommendationOutcome.NoIrrigationNeeded, decide(temp = null).recommendation)
        assertEquals(RecommendationOutcome.HealthyRange, decide().recommendation)
    }

    @Test
    fun `a storm is a reason of its own`() {
        assertTrue(ReasonOutcome.StormExpected in decide(storm = true).reasons)
        assertFalse(ReasonOutcome.StormExpected in decide().reasons)
    }
}
