package com.krishinirnay.waterbalance

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.waterbalance.CropWaterTable
import com.krishinirnay.core.waterbalance.GrowthStage
import com.krishinirnay.core.waterbalance.MissingFact
import com.krishinirnay.core.waterbalance.PastDay
import com.krishinirnay.core.waterbalance.SoilTexture
import com.krishinirnay.core.waterbalance.SoilWater
import com.krishinirnay.core.waterbalance.WaterBalance
import com.krishinirnay.core.waterbalance.Watering
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterBalanceTest {
    private val today = LocalDate.of(2026, 12, 11)

    private fun days(count: Int = 30, rain: (daysAgo: Int) -> Float = { 0f }) =
        (count downTo 1).map { PastDay(today.minusDays(it.toLong()), highC = 32f, lowC = 18f, rainMm = rain(it)) }

    private fun estimate(
        crop: Crop? = Crop.COTTON,
        soil: SoilTexture? = SoilTexture.CLAY,
        lat: Double? = 21.1,
        sowing: LocalDate? = null,
        stage: GrowthStage? = GrowthStage.MID,
        days: List<PastDay> = days(),
        waterings: List<Watering> = emptyList(),
    ) = WaterBalance.estimate(crop, soil, lat, sowing, stage, days, waterings)

    private fun SoilWater.percent() = (this as SoilWater.Estimated).percent

    @Test
    fun `sunshine matches FAO-56 example 8`() {
        // Example 8: 3 September, 20° south, Ra = 32.2 MJ/m²/day, printed as 13.1 mm/day.
        val ra = WaterBalance.sunshineMm(-20.0, LocalDate.of(2025, 9, 3).dayOfYear)
        assertEquals(32.2 * 0.408, ra, 0.05)
    }

    @Test
    fun `reference water use follows the Hargreaves formula`() {
        val day = PastDay(today, highC = 32f, lowC = 18f, rainMm = 0f)
        val expected = 0.0023 * (25 + 17.8) * Math.sqrt(14.0) * WaterBalance.sunshineMm(21.1, today.dayOfYear)
        assertEquals(expected, WaterBalance.referenceEt(day, 21.1).toDouble(), 0.001)
        assertTrue("a December day in Nagpur uses a few mm", WaterBalance.referenceEt(day, 21.1) in 3f..5f)
    }

    @Test
    fun `soaking rain yesterday means a nearly full soil`() {
        assertTrue(estimate(days = days { if (it == 1) 300f else 0f }).percent() > 95f)
    }

    @Test
    fun `the soil gets drier with every dry day after the rain`() {
        val after3 = estimate(days = days { if (it == 4) 300f else 0f }).percent()
        val after12 = estimate(days = days { if (it == 13) 300f else 0f }).percent()
        assertTrue("$after3 should be wetter than $after12", after3 > after12 + 10)
    }

    @Test
    fun `sandy soil dries faster than clay`() {
        val rain = days { if (it == 8) 300f else 0f }
        assertTrue(estimate(soil = SoilTexture.SANDY, days = rain).percent() < estimate(soil = SoilTexture.CLAY, days = rain).percent())
    }

    @Test
    fun `without rain the last watering has to be known`() {
        assertEquals(SoilWater.Missing(MissingFact.LAST_WATERING), estimate(days = days(10)))
        assertTrue(estimate(days = days(10), waterings = listOf(Watering(today.minusDays(2)))).percent() > 80f)
    }

    @Test
    fun `a measured watering adds only what was given`() {
        val rain = days { if (it == 10) 300f else 0f }
        val dry = estimate(days = rain).percent()
        val some = estimate(days = rain, waterings = listOf(Watering(today.minusDays(1), depthMm = 10f))).percent()
        // 10 mm on a root zone that holds 160 mm is 6.25 %.
        assertEquals(6.25f, some - dry, 0.7f)
    }

    @Test
    fun `every missing fact is named instead of guessed`() {
        assertEquals(SoilWater.Missing(MissingFact.CROP), estimate(crop = null))
        assertEquals(SoilWater.Missing(MissingFact.CROP), estimate(crop = Crop.RICE)) // stands in water
        assertEquals(SoilWater.Missing(MissingFact.SOIL), estimate(soil = null))
        assertEquals(SoilWater.Missing(MissingFact.WEATHER), estimate(lat = null))
        assertEquals(SoilWater.Missing(MissingFact.WEATHER), estimate(days = days(3)))
        assertEquals(SoilWater.Missing(MissingFact.CROP_STAGE), estimate(stage = null))
        assertEquals(SoilWater.Missing(MissingFact.CROP_STAGE), estimate(crop = Crop.CHICKPEA, stage = null, sowing = today.minusDays(30)))
    }

    @Test
    fun `the crop coefficient follows the four stages`() {
        val cotton = CropWaterTable.forCrop(Crop.COTTON)!!
        fun kc(day: Long) = WaterBalance.kc(cotton, today, today.minusDays(day), null)
        assertEquals(0.35f, kc(10), 0.001f)
        assertEquals((0.35f + 1.175f) / 2, kc(55), 0.001f) // middle of the 50 development days
        assertEquals(1.175f, kc(100), 0.001f)
        assertEquals(0.60f, kc(180), 0.001f)
        assertEquals(0.60f, kc(400), 0.001f) // long after harvest it stays at the end value
    }

    @Test
    fun `soil words in three languages are understood and unclear ones are not guessed`() {
        assertEquals(SoilTexture.CLAY, SoilTexture.from("Black Soil"))
        assertEquals(SoilTexture.CLAY, SoilTexture.from("काळी माती"))
        assertEquals(SoilTexture.SANDY_LOAM, SoilTexture.from("sandy loam"))
        assertEquals(SoilTexture.LOAM, SoilTexture.from("दोमट मिट्टी"))
        assertEquals(SoilTexture.SANDY, SoilTexture.from("Sandy Soil"))
        assertNull(SoilTexture.from("Red Soil"))
        assertNull(SoilTexture.from(""))
    }

    @Test
    fun `crop names in three languages are understood`() {
        assertEquals(Crop.COTTON, Crop.from(" Kapas "))
        assertEquals(Crop.SUGARCANE, Crop.from("ऊस"))
        assertEquals(Crop.CAPSICUM, Crop.from("Bell Pepper"))
        assertNull(Crop.from("coconut"))
        assertNull(Crop.from(null))
    }
}
