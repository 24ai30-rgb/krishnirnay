package com.krishinirnay.feature.crophealth

import com.krishinirnay.core.designsystem.strings.AppStrings

/**
 * The crops the server's disease models know. [serverName] is what
 * POST /v1/predict/disease expects as `crop`; [spellings] match the free-text
 * crop from onboarding (lower case, no spaces).
 */
enum class ScanCrop(val serverName: String, private vararg val spellings: String) {
    SOYBEAN("Soybean", "soybean", "soyabean", "soya", "सोयाबीन"),
    WHEAT("Wheat", "wheat", "gehu", "gehun", "gahu", "गेहूं", "गेहूँ", "गेहू", "गहू"),
    TOMATO("Tomato", "tomato", "tamatar", "टमाटर", "टोमॅटो"),
    POTATO("Potato", "potato", "aloo", "batata", "आलू", "बटाटा"),
    CORN("Corn", "corn", "maize", "makka", "मक्का", "मका"),
    PEPPER("Pepper", "pepper", "bellpepper", "capsicum", "shimlamirch", "शिमलामिर्च", "ढोबळीमिरची"),
    APPLE("Apple", "apple", "seb", "सेब", "सफरचंद");

    fun label(s: AppStrings): String = when (this) {
        SOYBEAN -> s.cropSoybean
        WHEAT -> s.cropWheat
        TOMATO -> s.cropTomato
        POTATO -> s.cropPotato
        CORN -> s.cropCorn
        PEPPER -> s.cropPepper
        APPLE -> s.cropApple
    }

    companion object {
        /** Null when no disease model covers [crop] (e.g. rice): the farmer then picks, we never guess. */
        fun from(crop: String?): ScanCrop? {
            val typed = crop.orEmpty().lowercase().replace(" ", "")
            return entries.firstOrNull { typed in it.spellings }
        }
    }
}
