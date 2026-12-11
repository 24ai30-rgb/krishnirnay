package com.krishinirnay.core.fertilizer

import java.time.LocalDate
import kotlinx.serialization.Serializable

/** The values printed on the farmer's government Soil Health Card. Every field can be left empty. */
@Serializable
data class SoilHealthCard(
    /** Available nitrogen, phosphorus and potassium, kg per hectare, as the card prints them. */
    val nitrogenKgHa: Float? = null,
    val phosphorusKgHa: Float? = null,
    val potassiumKgHa: Float? = null,
    val ph: Float? = null,
    val organicCarbonPct: Float? = null,
    /** Electrical conductivity, dS/m. */
    val ec: Float? = null,
    /** Sulphur and zinc, mg per kg (ppm). */
    val sulphurPpm: Float? = null,
    val zincPpm: Float? = null,
    /** Day of the soil test, yyyy-MM-dd. */
    val testDate: String? = null,
    val photoPath: String? = null,
) {
    val hasNutrients get() = nitrogenKgHa != null || phosphorusKgHa != null || potassiumKgHa != null

    val testedOn: LocalDate? get() = testDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The app asks for a new test after 3 years (limit set in the project brief). */
    fun isOld(today: LocalDate): Boolean = testedOn?.let { it.plusYears(VALID_YEARS) < today } == true
}

private const val VALID_YEARS = 3L

enum class Rating { LOW, MEDIUM, HIGH }

/**
 * Limits from the "Soil Rating Chart" of TNAU, https://agritech.tnau.ac.in/agriculture/agri_soil_soilratingchart.html
 * (nitrogen 240/480, phosphorus 11/22, potassium 110/280 kg/ha; organic carbon 0.5/0.75 %; EC 1 and 4; pH 6.0/8.5).
 *
 * TODO(source): sulphur and zinc limits are not on that page, so those two values are shown without a rating.
 */
object SoilRatings {
    fun nitrogen(kgHa: Float) = rate(kgHa, 240f, 480f)
    fun phosphorus(kgHa: Float) = rate(kgHa, 11f, 22f)
    fun potassium(kgHa: Float) = rate(kgHa, 110f, 280f)
    fun organicCarbon(pct: Float) = rate(pct, 0.5f, 0.75f)

    enum class Ph { ACID, NORMAL, ALKALINE }

    fun ph(value: Float): Ph = when {
        value < 6.0f -> Ph.ACID
        value <= 8.5f -> Ph.NORMAL
        else -> Ph.ALKALINE
    }

    /** Below 1 the salt does no harm, above 4 it harms most crops. */
    fun salt(ec: Float) = rate(ec, 1f, 4f)

    private fun rate(value: Float, mediumFrom: Float, highAbove: Float) = when {
        value < mediumFrom -> Rating.LOW
        value <= highAbove -> Rating.MEDIUM
        else -> Rating.HIGH
    }
}
