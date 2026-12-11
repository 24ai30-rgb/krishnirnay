package com.krishinirnay.core.waterbalance

import com.krishinirnay.core.crop.Crop
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** One finished day of weather. */
data class PastDay(val date: LocalDate, val highC: Float, val lowC: Float, val rainMm: Float)

/** [depthMm] is null when the farmer only said "I watered": then the root zone counts as full again. */
data class Watering(val date: LocalDate, val depthMm: Float? = null)

sealed interface SoilWater {
    /** [percent] of the water the crop can use: 100 = soil full, 0 = the plant can't take any more. */
    data class Estimated(val percent: Float) : SoilWater

    /** The estimate needs one more fact. Never replaced with a guess. */
    data class Missing(val what: MissingFact) : SoilWater
}

enum class MissingFact { CROP, CROP_STAGE, SOIL, WEATHER, LAST_WATERING }

/**
 * The no-sensor mode: a daily bookkeeping of water in and water out of the root zone, FAO-56 chapter 8 (Eq. 85)
 * without the two terms the app can't know (capillary rise and runoff). Pure Kotlin, no network.
 */
object WaterBalance {

    /** Fewer days than this say too little about the soil. */
    const val MIN_DAYS = 7

    /**
     * How wet the soil was on the first day is not known, so the balance runs twice: once from full, once from empty.
     * When both runs end this close together, the starting point no longer matters.
     */
    const val START_FORGOTTEN_WITHIN = 0.10f

    fun estimate(
        crop: Crop?,
        soil: SoilTexture?,
        latitudeDeg: Double?,
        sowingDate: LocalDate?,
        stage: GrowthStage?,
        days: List<PastDay>,
        waterings: List<Watering> = emptyList(),
    ): SoilWater {
        val water = crop?.let(CropWaterTable::forCrop) ?: return SoilWater.Missing(MissingFact.CROP)
        if (soil == null) return SoilWater.Missing(MissingFact.SOIL)
        if (latitudeDeg == null || days.size < MIN_DAYS) return SoilWater.Missing(MissingFact.WEATHER)
        if ((sowingDate == null || water.stageDays == null) && stage == null) return SoilWater.Missing(MissingFact.CROP_STAGE)

        val ordered = days.sortedBy { it.date }
        fun run(startDepletion: Float): Float = ordered.fold(startDepletion) { share, day ->
            val total = totalWaterMm(water, soil, day.date, sowingDate, stage)
            val watered = waterings.filter { it.date == day.date }
            val before = if (watered.any { it.depthMm == null }) 0f else share * total
            val stress = stressFactor(before, total, water.depletion)
            val use = stress * kc(water, day.date, sowingDate, stage) * referenceEt(day, latitudeDeg)
            val added = day.rainMm + watered.sumOf { (it.depthMm ?: 0f).toDouble() }.toFloat()
            ((before - added).coerceAtLeast(0f) + use).coerceIn(0f, total) / total
        }

        val fromFull = run(0f)
        val fromEmpty = run(1f)
        if (abs(fromFull - fromEmpty) > START_FORGOTTEN_WITHIN) return SoilWater.Missing(MissingFact.LAST_WATERING)
        return SoilWater.Estimated(((1 - (fromFull + fromEmpty) / 2) * 100).coerceIn(0f, 100f))
    }

    /** Hargreaves, FAO-56 Eq. 52: ET0 = 0.0023 (Tmean + 17.8) (Tmax − Tmin)^0.5 Ra, in mm a day. */
    fun referenceEt(day: PastDay, latitudeDeg: Double): Float {
        val mean = (day.highC + day.lowC) / 2
        val range = (day.highC - day.lowC).coerceAtLeast(0f)
        return (0.0023 * (mean + 17.8) * sqrt(range.toDouble()) * sunshineMm(latitudeDeg, day.date.dayOfYear)).toFloat().coerceAtLeast(0f)
    }

    /** Extraterrestrial radiation as evaporation, mm a day: FAO-56 Eq. 21 to 25, with 1 MJ/m² = 0.408 mm (Eq. 20). */
    fun sunshineMm(latitudeDeg: Double, dayOfYear: Int): Double {
        val lat = latitudeDeg * PI / 180
        val angle = 2 * PI * dayOfYear / 365
        val distance = 1 + 0.033 * cos(angle)
        val tilt = 0.409 * sin(angle - 1.39)
        val sunset = acos((-tan(lat) * tan(tilt)).coerceIn(-1.0, 1.0))
        val megajoule = 24 * 60 / PI * 0.0820 * distance * (sunset * sin(lat) * sin(tilt) + cos(lat) * cos(tilt) * sin(sunset))
        return megajoule * 0.408
    }

    /** Ks, FAO-56 Eq. 84: a plant in dry soil drinks less. */
    private fun stressFactor(depletedMm: Float, totalMm: Float, p: Float): Float {
        val easy = p * totalMm
        return if (depletedMm <= easy) 1f else ((totalMm - depletedMm) / ((1 - p) * totalMm)).coerceIn(0f, 1f)
    }

    private fun totalWaterMm(water: CropWater, soil: SoilTexture, date: LocalDate, sowing: LocalDate?, stage: GrowthStage?): Float =
        1000 * soil.waterHolding * rootDepth(water, date, sowing, stage)

    /** Roots grow evenly from sowing to the start of the mid-season (FAO-56 Annex 8). */
    private fun rootDepth(water: CropWater, date: LocalDate, sowing: LocalDate?, stage: GrowthStage?): Float {
        val start = CropWaterTable.ROOT_DEPTH_AT_SOWING_M
        val grown = dayOfSeason(water, date, sowing)?.let { (day, stages) -> day.toFloat() / (stages[0] + stages[1]) }
            ?: when (stage) {
                GrowthStage.INITIAL, null -> 0f
                GrowthStage.DEVELOPMENT -> 0.5f
                GrowthStage.MID, GrowthStage.LATE -> 1f
            }
        return start + (water.rootDepthM - start) * grown.coerceIn(0f, 1f)
    }

    /** The crop coefficient curve of FAO-56 chapter 6: flat, rising, flat, falling. */
    internal fun kc(water: CropWater, date: LocalDate, sowing: LocalDate?, stage: GrowthStage?): Float {
        val season = dayOfSeason(water, date, sowing) ?: return when (stage) {
            GrowthStage.INITIAL, null -> water.kcInitial
            GrowthStage.DEVELOPMENT -> mid(water.kcInitial, water.kcMid)
            GrowthStage.MID -> water.kcMid
            GrowthStage.LATE -> mid(water.kcMid, water.kcEnd)
        }
        val (day, s) = season
        val toDev = s[0]
        val toMid = toDev + s[1]
        val toLate = toMid + s[2]
        return when {
            day <= toDev -> water.kcInitial
            day <= toMid -> between(water.kcInitial, water.kcMid, (day - toDev).toFloat() / s[1])
            day <= toLate -> water.kcMid
            else -> between(water.kcMid, water.kcEnd, (day - toLate).toFloat() / s[3])
        }
    }

    private fun dayOfSeason(water: CropWater, date: LocalDate, sowing: LocalDate?): Pair<Int, List<Int>>? {
        val stages = water.stageDays ?: return null
        return sowing?.let { ChronoUnit.DAYS.between(it, date).toInt().coerceAtLeast(0) to stages }
    }

    private fun between(from: Float, to: Float, share: Float) = from + (to - from) * share.coerceIn(0f, 1f)
}
