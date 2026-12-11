package com.krishinirnay.core.crop

/**
 * The crop stages a farmer can pick. [key] is what is saved: the exact names the region rules, the second-opinion
 * model and [com.krishinirnay.core.waterbalance.CropWaterTable.stageFromText] already read.
 */
enum class CropStage(val key: String, val en: String, val hi: String, val mr: String) {
    GERMINATION("Germination", "Just sown", "अभी बोई है", "नुकतीच पेरणी"),
    SEEDLING("Seedling Stage", "Small plants", "छोटे पौधे", "लहान रोपे"),
    VEGETATIVE("Vegetative Growth / Root or Tuber Development", "Growing leaves", "पत्ते बढ़ रहे हैं", "पाने वाढत आहेत"),
    FLOWERING("Flowering", "Flowering", "फूल आए हैं", "फुलोरा"),
    FRUITING("Fruit/Grain/Bulb Formation", "Fruit, grain or boll", "फल, दाना या टिंडा", "फळ, दाणे किंवा बोंड"),
    MATURATION("Maturation", "Getting ripe", "पक रही है", "पिकत आहे"),
    HARVEST("Harvest", "Ready to harvest", "कटाई के लिए तैयार", "काढणीस तयार"),
    ;

    companion object {
        fun from(saved: String): CropStage? = entries.firstOrNull { it.key.equals(saved.trim(), ignoreCase = true) }
    }
}

/** Soils the farmer can pick, by the names the rules and the water balance already understand. */
enum class SoilType(val key: String, val en: String, val hi: String, val mr: String) {
    BLACK("Black Soil", "Black soil", "काली मिट्टी", "काळी माती"),
    CLAY("Clay Soil", "Sticky clay", "चिकनी मिट्टी", "चिकणमाती"),
    LOAM("Loam Soil", "Soft loam", "दोमट मिट्टी", "पोयटा माती"),
    SANDY_LOAM("Sandy Loam", "Sandy loam", "बलुई दोमट", "वाळूमिश्रित पोयटा"),
    SANDY("Sandy Soil", "Sandy soil", "रेतीली मिट्टी", "वाळूची माती"),
    ;

    companion object {
        fun from(saved: String): SoilType? = entries.firstOrNull { it.key.equals(saved.trim(), ignoreCase = true) }
    }
}
