package com.krishinirnay.core.crop

/**
 * The crops the app has facts about. The farmer's crop is free text in three languages; [from] is the one place it
 * is matched. An unknown crop is null and the caller says "not available for this crop yet" instead of guessing.
 */
enum class Crop(val en: String, val hi: String, val mr: String, private vararg val otherNames: String) {
    COTTON("Cotton", "कपास", "कापूस", "kapas", "kapus", "narma"),
    SOYBEAN("Soybean", "सोयाबीन", "सोयाबीन", "soyabean", "soya"),
    RICE("Rice", "धान", "भात", "paddy", "dhan", "bhat", "chawal", "चावल", "तांदूळ"),
    WHEAT("Wheat", "गेहूं", "गहू", "gehu", "gehun", "gahu", "गेहूँ", "गेहू"),
    MAIZE("Maize", "मक्का", "मका", "corn", "makka", "maka"),
    SORGHUM("Sorghum", "ज्वार", "ज्वारी", "jowar", "jwari"),
    PEARL_MILLET("Pearl millet", "बाजरा", "बाजरी", "bajra", "bajri", "cumbu"),
    FINGER_MILLET("Finger millet", "रागी", "नाचणी", "ragi", "nachni", "मंडुआ"),
    CHICKPEA("Chickpea", "चना", "हरभरा", "chana", "gram", "harbhara", "bengalgram"),
    PIGEON_PEA("Pigeon pea", "अरहर", "तूर", "tur", "arhar", "redgram", "toor"),
    GREEN_GRAM("Green gram", "मूंग", "मूग", "moong", "mung", "mug"),
    BLACK_GRAM("Black gram", "उड़द", "उडीद", "urad", "udid"),
    GROUNDNUT("Groundnut", "मूंगफली", "भुईमूग", "peanut", "mungfali", "bhuimug"),
    SESAME("Sesame", "तिल", "तीळ", "til", "gingelly"),
    SUGARCANE("Sugarcane", "गन्ना", "ऊस", "ganna", "us", "oos"),
    POTATO("Potato", "आलू", "बटाटा", "aloo", "batata"),
    TOMATO("Tomato", "टमाटर", "टोमॅटो", "tamatar"),
    ONION("Onion", "प्याज", "कांदा", "pyaj", "pyaz", "kanda"),
    CHILLI("Chilli", "मिर्च", "मिरची", "chili", "mirch", "mirchi"),
    CAPSICUM("Capsicum", "शिमला मिर्च", "ढोबळी मिरची", "bellpepper", "pepper", "shimlamirch"),
    APPLE("Apple", "सेब", "सफरचंद", "seb");

    private val spellings = (listOf(en, hi, mr) + otherNames).map(::plain)

    companion object {
        fun from(typed: String?): Crop? {
            val name = plain(typed.orEmpty()).ifEmpty { return null }
            return entries.firstOrNull { name in it.spellings }
        }
    }
}

/** Outside the enum on purpose: a companion does not exist yet while the crops themselves are being created. */
private fun plain(text: String) = text.trim().lowercase().replace(" ", "").replace("-", "")
