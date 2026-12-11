package com.krishinirnay.explain

import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.explain.DecisionExplainer
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionExplainerTest {
    private fun input(
        moisture: Float = 60f,
        source: MoistureSource = MoistureSource.SENSOR,
        temp: Float? = 25f,
        rain: RainOutlook = RainOutlook.DRY,
        disease: RiskLevel? = null,
        pest: RiskLevel? = null,
        storm: Boolean = false,
        online: Boolean = true,
        problems: List<SensorProblem> = emptyList(),
    ) = DecisionInput(
        sensors = SensorReading(moisture, temp, 55f, timestamp = Instant.EPOCH, moistureSource = source),
        modelOutput = null,
        diseaseResult = disease?.let { DiseaseResult("x", "Tomato Late blight", 0.9f, it, "v", Instant.EPOCH) },
        deviceOnline = online,
        pestResult = pest?.let { PestResult(true, "Aphid", 0.9f, it, "v", Instant.EPOCH) },
        rainOutlook = rain,
        sensorProblems = problems,
        stormExpected = storm,
    )

    private fun explain(input: DecisionInput, s: AppStrings = EnglishStrings) = DecisionExplainer.explain(DecisionEngine.evaluate(input), s)

    /** Every kind of decision the engine can make, so "any decision can be explained offline" is really checked. */
    private val everyDecision = listOf(10f, 30f, 60f).flatMap { moisture ->
        MoistureSource.entries.flatMap { source ->
            listOf(null, 25f, 35f, 42f).flatMap { temp ->
                RainOutlook.entries.flatMap { rain ->
                    listOf(null, RiskLevel.MEDIUM, RiskLevel.HIGH).flatMap { scan ->
                        listOf(
                            input(moisture, source, temp, rain, disease = scan),
                            input(moisture, source, temp, rain, pest = scan, storm = true, online = false),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `every decision gets 2 to 4 sentences in all three languages`() {
        val seen = everyDecision.map { DecisionEngine.evaluate(it).recommendation }.toSet()
        assertEquals("all 13 recommendations are covered", 13, seen.size)
        everyDecision.forEach { case ->
            listOf(EnglishStrings, HindiStrings, MarathiStrings).forEach { s ->
                val lines = explain(case, s)
                assertTrue("$lines", lines.size in 2..4)
                assertTrue("$lines", lines.all { it.isNotBlank() && it.trimEnd().last() in ".।" && !unfilled.containsMatchIn(it) })
            }
        }
    }

    /** A template that was never filled in, e.g. "%s" or "%.0f". */
    private val unfilled = Regex("""%\d*\.?\d*[sdf]|null""")

    @Test
    fun `the three languages really differ`() {
        val case = input(moisture = 10f)
        assertEquals(3, listOf(EnglishStrings, HindiStrings, MarathiStrings).map { explain(case, it) }.toSet().size)
    }

    @Test
    fun `dry soil is explained simply`() {
        assertEquals(
            listOf("Water the crop now.", "The soil is very dry: 12% water.", "The temperature is fine: 25 °C.", "Acting now can help prevent crop loss."),
            explain(input(moisture = 12f)),
        )
    }

    @Test
    fun `waiting for rain says why`() {
        val lines = explain(input(moisture = 30f, rain = RainOutlook.RAIN_EXPECTED_SOON))
        assertEquals("Do not water today. Wait for the rain.", lines[0])
        assertTrue("$lines", "Rain is likely soon." in lines)
    }

    @Test
    fun `an estimate, a broken sensor and a storm are always mentioned`() {
        assertTrue(explain(input(source = MoistureSource.ESTIMATED)).any { "estimate" in it })
        val broken = input(source = MoistureSource.NONE, problems = listOf(SensorProblem(SensorKind.SOIL_MOISTURE, SensorFault.STUCK)))
        assertTrue(explain(broken).any { it.startsWith("Sensor problem") })
        assertTrue(explain(input(moisture = 10f, temp = 42f, storm = true)).any { "thunderstorm" in it })
    }
}
