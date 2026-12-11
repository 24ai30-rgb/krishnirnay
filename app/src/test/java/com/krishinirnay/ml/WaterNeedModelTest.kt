package com.krishinirnay.ml

import android.content.Context
import com.krishinirnay.core.common.DispatcherProvider
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.ml.ModelFacts
import com.krishinirnay.core.ml.OnnxModelRunner
import com.krishinirnay.core.ml.WaterNeed
import com.krishinirnay.core.ml.WaterNeedModel
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Runs the real bundled model file with the same ONNX Runtime version the phone uses. */
class WaterNeedModelTest {
    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
        override val io = Dispatchers.Unconfined
    }
    private val context = mockk<Context> {
        every { assets } returns mockk { every { open(any()) } answers { File("src/main/assets/${firstArg<String>()}").inputStream() } }
    }
    private val runner = OnnxModelRunner(context, dispatchers)
    private val model = WaterNeedModel(runner, context, dispatchers)

    private fun farm(crop: String = "Wheat", soil: String = "Black Soil", stage: String = "Germination") =
        FarmerProfile(name = "", phone = "", location = "", farmSizeAcres = 1f, crops = listOf(crop), soilType = soil, seedlingStage = stage)

    private fun reading(moisture: Float = 10f, temperature: Float? = 34f, source: MoistureSource = MoistureSource.SENSOR) =
        SensorReading(moisture, temperature, 60f, timestamp = Instant.EPOCH, moistureSource = source)

    @Test
    fun `the phone gives the same numbers as the server on every fixed example`() = runBlocking {
        val text = File("src/main/assets/${WaterNeedModel.FACTS_ASSET_PATH}").readText()
        val facts = Json { ignoreUnknownKeys = true }.decodeFromString<ModelFacts>(text)
        val golden = Json.parseToJsonElement(text).jsonObject.getValue("golden").jsonArray
        assertEquals(40, golden.size)
        golden.map { it.jsonObject }.forEach { g ->
            fun text(key: String) = g.getValue(key).jsonPrimitive.content
            fun number(key: String) = g.getValue(key).jsonPrimitive.float
            val row = facts.row(text("crop"), text("soil"), text("stage"), number("moisture"), number("temperature"), number("humidity"))
            val expected = g.getValue("probabilities").jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
            assertEquals(expected.toList().toString(), 0f, largestGap(expected, runner.run(row!!)!!), 1e-4f)
        }
    }

    private fun largestGap(a: FloatArray, b: FloatArray) = a.indices.maxOf { kotlin.math.abs(a[it] - b[it]) }

    @Test
    fun `dry wheat in the heat needs water, wet wheat does not`() = runBlocking {
        assertEquals(WaterNeed.NEEDS_WATER, model.opinion(farm(), reading(moisture = 10f))?.need)
        assertEquals(WaterNeed.NO_WATER_NEEDED, model.opinion(farm(), reading(moisture = 95f))?.need)
    }

    /** Why the model is never allowed to decide: its practice data calls bone-dry soil fine on a cool day. */
    @Test
    fun `the model is wrong about dry soil on a cool day`() = runBlocking {
        assertEquals(WaterNeed.NO_WATER_NEEDED, model.opinion(farm(), reading(moisture = 3f, temperature = 20f))?.need)
    }

    @Test
    fun `no opinion for a crop it never saw or a value that is missing`() = runBlocking {
        assertNull(model.opinion(farm(crop = "Cotton"), reading()))
        assertNull(model.opinion(farm(stage = ""), reading()))
        assertNull(model.opinion(farm(), reading(temperature = null)))
        assertNull(model.opinion(farm(), reading(source = MoistureSource.NONE)))
        assertNotNull(model.opinion(farm(crop = "gehu"), reading()))
    }
}
