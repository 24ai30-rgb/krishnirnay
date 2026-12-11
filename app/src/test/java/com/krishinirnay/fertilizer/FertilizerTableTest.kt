package com.krishinirnay.fertilizer

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.model.IrrigationMethod
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.fertilizer.DoseKind
import com.krishinirnay.core.fertilizer.FertilizerAdvisor
import com.krishinirnay.core.fertilizer.FertilizerInput
import com.krishinirnay.core.fertilizer.FertilizerRecommendation
import com.krishinirnay.core.fertilizer.FertilizerTable
import com.krishinirnay.core.fertilizer.NutrientDeficiency
import com.krishinirnay.core.fertilizer.Rating
import com.krishinirnay.core.fertilizer.SoilHealthCard
import com.krishinirnay.core.fertilizer.SoilRatings
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The real data file of the app, not a copy. */
internal val doseTable = FertilizerTable.parse(File("src/main/assets/data/fertilizer_doses.csv").readText())

class FertilizerTableTest {
    private val today = LocalDate.of(2026, 12, 11)

    private fun input(crop: String?, method: IrrigationMethod? = IrrigationMethod.RAIN_FED, card: SoilHealthCard? = null, n: Float? = null) =
        FertilizerInput(
            crop = crop, cropVariety = null, soilType = null, cropStage = null, farmAreaAcres = null, soilMoisturePct = null,
            nitrogenPpm = n, phosphorusPpm = null, potassiumPpm = null, irrigationMethod = method,
            soilCard = card, doseTable = doseTable, today = today,
        )

    @Test
    fun `every row names its source and has complete nitrogen parts`() {
        assertTrue(doseTable.size >= 30)
        doseTable.forEach { row ->
            assertTrue("$row", row.source.length > 10 && row.url.startsWith("https://"))
            assertTrue("$row", row.nitrogen > 0 && row.phosphate > 0 && row.potash > 0)
            if (row.nitrogenParts.isNotEmpty()) assertEquals("$row", 100, row.nitrogenParts.sumOf { it.percent })
        }
    }

    @Test
    fun `no sensor and no card gives the cited general dose`() {
        val result = FertilizerAdvisor.recommend(input("Soybean")) as FertilizerRecommendation.General
        assertEquals(listOf(Triple(20f, 40f, 20f)), result.doses.map { Triple(it.nitrogen, it.phosphate, it.potash) })
        val text = EnglishStrings.textFor(result)
        assertTrue(text, "General advice: test your soil for exact doses." in text)
        assertTrue(text, "nitrogen 8 kg, phosphate 16 kg, potash 8 kg" in text)
        assertTrue(text, "Source: TNAU" in text)
        assertTrue(text, "Soil Health Card" in text)
    }

    @Test
    fun `water decides which row is used`() {
        fun n(method: IrrigationMethod?) =
            (FertilizerAdvisor.recommend(input("Groundnut", method)) as FertilizerRecommendation.General).doses.map { it.nitrogen }
        assertEquals(listOf(10f), n(IrrigationMethod.RAIN_FED))
        assertEquals(listOf(25f), n(IrrigationMethod.DRIP))
        assertEquals(listOf(10f, 25f), n(null))
    }

    @Test
    fun `a crop without a cited dose says so and tells the next step`() {
        val result = FertilizerAdvisor.recommend(input("Coconut"))
        assertEquals(FertilizerRecommendation.NotAvailableForCrop("Coconut"), result)
        listOf(EnglishStrings, HindiStrings, MarathiStrings).forEach { s ->
            val text = s.textFor(result)
            assertTrue(text, "Coconut" in text && "soilhealth.dac.gov.in" in text)
        }
        // Rain-fed cotton: the two official numbers contradict each other, so there is no row.
        assertEquals(FertilizerRecommendation.NotAvailableForCrop("Cotton"), FertilizerAdvisor.recommend(input("Cotton")))
    }

    @Test
    fun `sensor comes before card and card before the general dose`() {
        val card = SoilHealthCard(nitrogenKgHa = 180f, phosphorusKgHa = 15f, potassiumKgHa = 300f, testDate = "2025-06-01")
        assertTrue(FertilizerAdvisor.recommend(input("Soybean", card = card, n = 10f)) is FertilizerRecommendation.Recommended)

        val fromCard = FertilizerAdvisor.recommend(input("Soybean", card = card)) as FertilizerRecommendation.FromCard
        assertEquals(
            mapOf(
                NutrientDeficiency.NITROGEN to Rating.LOW,
                NutrientDeficiency.PHOSPHORUS to Rating.MEDIUM,
                NutrientDeficiency.POTASSIUM to Rating.HIGH,
            ),
            fromCard.ratings,
        )
        assertFalse(fromCard.cardIsOld)
        val text = EnglishStrings.textFor(fromCard)
        assertTrue(text, "Based on your Soil Health Card dated 01-06-2025." in text && "Do not skip Nitrogen" in text)
    }

    @Test
    fun `a card older than three years asks for a new test`() {
        val limit = SoilHealthCard(nitrogenKgHa = 180f, testDate = "2023-12-11")
        assertFalse(limit.isOld(today))
        assertTrue(limit.copy(testDate = "2023-12-10").isOld(today))
        assertFalse(limit.copy(testDate = null).isOld(today))
    }

    @Test
    fun `a card without any nutrient is ignored`() {
        assertTrue(FertilizerAdvisor.recommend(input("Soybean", card = SoilHealthCard(ph = 7f))) is FertilizerRecommendation.General)
    }

    @Test
    fun `ratings follow the TNAU soil rating chart`() {
        assertEquals(listOf(Rating.LOW, Rating.MEDIUM, Rating.MEDIUM, Rating.HIGH), listOf(239f, 240f, 480f, 481f).map(SoilRatings::nitrogen))
        assertEquals(listOf(Rating.LOW, Rating.MEDIUM, Rating.HIGH), listOf(10.9f, 22f, 22.1f).map(SoilRatings::phosphorus))
        assertEquals(listOf(Rating.LOW, Rating.MEDIUM, Rating.HIGH), listOf(109f, 280f, 281f).map(SoilRatings::potassium))
        assertEquals(
            listOf(SoilRatings.Ph.ACID, SoilRatings.Ph.NORMAL, SoilRatings.Ph.ALKALINE),
            listOf(5.9f, 8.5f, 8.6f).map(SoilRatings::ph),
        )
    }

    @Test
    fun `bags give back the same nutrients and never too much nitrogen`() {
        doseTable.forEach { dose ->
            val b = FertilizerTable.bagsFor(dose)
            assertEquals("$dose", dose.nitrogenPerAcre, b.urea * 0.46f + b.dap * 0.18f, 0.01f)
            assertEquals("$dose", dose.phosphatePerAcre, b.dap * 0.46f + b.ssp * 0.16f, 0.01f)
            assertEquals("$dose", dose.potashPerAcre, b.mop * 0.60f, 0.01f)
        }
        // Irrigated soybean needs little nitrogen and much phosphate: DAP alone would overshoot.
        val soybean = doseTable.first { it.crop == Crop.SOYBEAN && it.phosphate == 80f }
        assertEquals(0f, FertilizerTable.bagsFor(soybean).dap)
    }

    @Test
    fun `hybrids and varieties are told apart`() {
        val maize = FertilizerTable.rowsFor(doseTable, Crop.MAIZE, IrrigationMethod.IRRIGATED)
        assertEquals(setOf(DoseKind.VARIETY, DoseKind.HYBRID), maize.map { it.kind }.toSet())
    }
}
