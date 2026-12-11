package com.krishinirnay.core.waterbalance

import com.krishinirnay.core.crop.Crop

/**
 * Every number here is copied from FAO Irrigation and Drainage Paper 56 (Allen et al., 1998),
 * https://www.fao.org/4/x0490e/x0490e00.htm:
 *  - Table 19: water a soil can hold for the crop (field capacity minus wilting point), m³/m³
 *  - Table 22: rooting depth (m) and the share [depletion] of that water the crop can use before it suffers
 *  - Table 12: crop coefficients Kc ini / mid / end
 *  - Table 11: length of the four growth stages in days
 * Where FAO prints a range, the middle of that range is used for soils and Kc end. For rooting depth the smaller value
 * is used, as the footnote of Table 22 asks for when scheduling irrigation.
 */
enum class SoilTexture(val waterHolding: Float) {
    SANDY(mid(0.05f, 0.11f)),       // Table 19 "Sand"
    SANDY_LOAM(mid(0.11f, 0.15f)),  // Table 19 "Sandy loam"
    LOAM(mid(0.13f, 0.18f)),        // Table 19 "Loam"
    CLAY(mid(0.12f, 0.20f));        // Table 19 "Clay"

    companion object {
        /**
         * Reads the farmer's own words. Black cotton soil counts as clay: it is a Vertisol, which by definition has at
         * least 30 % clay (World Reference Base for Soil Resources, FAO). Red and alluvial soils can have any texture,
         * so they stay null and the farmer is asked how the soil feels.
         */
        fun from(text: String?): SoilTexture? {
            val t = text.orEmpty().lowercase()
            return when {
                listOf("sandy loam", "बलुई दोमट", "वाळूमिश्रित").any { it in t } -> SANDY_LOAM
                listOf("black", "clay", "kali", "काली", "काळी", "चिकनी", "चिकण").any { it in t } -> CLAY
                listOf("loam", "दोमट", "पोयटा").any { it in t } -> LOAM
                listOf("sand", "बलुई", "रेतीली", "वाळू", "रेताड").any { it in t } -> SANDY
                else -> null
            }
        }
    }
}

enum class GrowthStage { INITIAL, DEVELOPMENT, MID, LATE }

data class CropWater(
    val rootDepthM: Float,
    val depletion: Float,
    val kcInitial: Float,
    val kcMid: Float,
    val kcEnd: Float,
    /** Days of initial, development, mid-season and late stage; null where Table 11 does not list the crop. */
    val stageDays: List<Int>?,
)

object CropWaterTable {
    /** FAO-56 Annex 8: "For many annual crops, Zr min can be estimated as 0.15 to 0.20 m". */
    const val ROOT_DEPTH_AT_SOWING_M = 0.15f

    /**
     * Rice is left out on purpose: it stands in water, so "how dry is the soil" is the wrong question.
     * Any other crop that is missing has no row in the FAO tables the app could copy.
     */
    private val rows = mapOf(
        Crop.COTTON to CropWater(1.0f, 0.65f, 0.35f, mid(1.15f, 1.20f), mid(0.70f, 0.50f), listOf(30, 50, 55, 45)),
        Crop.SOYBEAN to CropWater(0.6f, 0.50f, 0.40f, 1.15f, 0.50f, listOf(20, 30, 60, 25)),
        Crop.WHEAT to CropWater(1.0f, 0.55f, 0.30f, 1.15f, mid(0.25f, 0.40f), listOf(15, 25, 50, 30)),
        Crop.MAIZE to CropWater(1.0f, 0.55f, 0.30f, 1.20f, mid(0.60f, 0.35f), listOf(20, 35, 40, 30)),
        Crop.SORGHUM to CropWater(1.0f, 0.55f, 0.30f, mid(1.00f, 1.10f), 0.55f, listOf(20, 35, 40, 30)),
        Crop.CHICKPEA to CropWater(0.6f, 0.50f, 0.40f, 1.00f, 0.35f, null),
        Crop.GREEN_GRAM to CropWater(0.6f, 0.45f, 0.40f, 1.05f, mid(0.60f, 0.35f), listOf(20, 30, 30, 20)),
        Crop.GROUNDNUT to CropWater(0.5f, 0.50f, 0.40f, 1.15f, 0.60f, listOf(25, 35, 45, 25)),
        Crop.SUGARCANE to CropWater(1.2f, 0.65f, 0.40f, 1.25f, 0.75f, listOf(35, 60, 190, 120)),
        Crop.POTATO to CropWater(0.4f, 0.35f, 0.50f, 1.15f, 0.75f, listOf(25, 30, 45, 30)),
        Crop.TOMATO to CropWater(0.7f, 0.40f, 0.60f, 1.15f, mid(0.70f, 0.90f), listOf(30, 40, 45, 30)),
        Crop.ONION to CropWater(0.3f, 0.30f, 0.70f, 1.05f, 0.75f, listOf(15, 25, 70, 40)),
        Crop.CAPSICUM to CropWater(0.5f, 0.30f, 0.60f, 1.05f, 0.90f, null),
    )

    fun forCrop(crop: Crop): CropWater? = rows[crop]

    /** The stage names the app's profile uses, matched to FAO's four stages. */
    fun stageFromText(text: String?): GrowthStage? {
        val t = text.orEmpty().lowercase()
        return when {
            t.isBlank() -> null
            listOf("germinat", "seedling", "sowing", "अंकुर", "रोप", "उगव").any { it in t } -> GrowthStage.INITIAL
            listOf("vegetat", "tiller", "growth", "वानस्पतिक", "वाढ").any { it in t } -> GrowthStage.DEVELOPMENT
            listOf("flower", "pollinat", "boll", "fruit", "pod", "grain", "bulb", "tuber", "फूल", "फल", "फुल", "फळ", "बोंड", "दाण").any { it in t } -> GrowthStage.MID
            listOf("matur", "ripen", "harvest", "पक", "काढणी", "कटाई").any { it in t } -> GrowthStage.LATE
            else -> null
        }
    }
}

internal fun mid(a: Float, b: Float) = (a + b) / 2
