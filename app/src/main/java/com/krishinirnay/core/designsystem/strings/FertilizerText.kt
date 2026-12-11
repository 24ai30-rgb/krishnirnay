package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.fertilizer.DoseKind
import com.krishinirnay.core.fertilizer.DoseWater
import com.krishinirnay.core.fertilizer.FertilizerDose
import com.krishinirnay.core.fertilizer.FertilizerRecommendation
import com.krishinirnay.core.fertilizer.FertilizerTable
import com.krishinirnay.core.fertilizer.Rating
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import com.krishinirnay.core.fertilizer.FertilizerType
import com.krishinirnay.core.fertilizer.NutrientDeficiency

private fun AppStrings.nameFor(nutrient: NutrientDeficiency): String = when (nutrient) {
    NutrientDeficiency.NITROGEN -> fertilizerNutrientNitrogenName
    NutrientDeficiency.PHOSPHORUS -> fertilizerNutrientPhosphorusName
    NutrientDeficiency.POTASSIUM -> fertilizerNutrientPotassiumName
}

private fun AppStrings.nameFor(type: FertilizerType): String = when (type) {
    FertilizerType.UREA -> fertilizerTypeUreaName
    FertilizerType.DAP -> fertilizerTypeDapName
    FertilizerType.MOP -> fertilizerTypeMopName
}

/** The main recommendation line — one sentence, farmer-facing. Callers append [fertilizerSafetyNote] separately so it always renders as its own, unmissable line. */
fun AppStrings.textFor(recommendation: FertilizerRecommendation): String = when (recommendation) {
    is FertilizerRecommendation.Recommended -> String.format(
        fertilizerRecommendedTemplate,
        nameFor(recommendation.nutrient),
        nameFor(recommendation.fertilizerType),
        "${recommendation.quantityRangeKgPerAcre.first}–${recommendation.quantityRangeKgPerAcre.last} kg/acre",
        textFor(recommendation.timing),
    )
    FertilizerRecommendation.NoActionNeeded -> fertilizerNoActionNeeded
    is FertilizerRecommendation.InsufficientData -> fertilizerInsufficientData + "\n" + howToGetSoilCard
    is FertilizerRecommendation.General -> (listOf(generalAdviceNote) + recommendation.doses.map(::doseText) + howToGetSoilCard)
        .joinToString("\n")
    is FertilizerRecommendation.FromCard -> cardText(recommendation)
    is FertilizerRecommendation.NotAvailableForCrop -> listOf(
        recommendation.crop?.let {
            tr(
                "Fertilizer advice is not available for $it yet.",
                "$it – इस फसल के लिए खाद की सलाह अभी उपलब्ध नहीं है।",
                "$it – या पिकासाठी खताचा सल्ला अजून उपलब्ध नाही.",
            )
        } ?: tr(
            "Add your crop in Farm Setup to get fertilizer advice.",
            "खाद की सलाह के लिए खेत सेटअप में अपनी फसल लिखें।",
            "खताच्या सल्ल्यासाठी शेत सेटअपमध्ये तुमचे पीक लिहा.",
        ),
        howToGetSoilCard,
    ).joinToString("\n")
}

val AppStrings.generalAdviceNote get() = tr(
    "General advice: test your soil for exact doses.",
    "सामान्य सलाह: सही मात्रा के लिए मिट्टी की जाँच कराएँ।",
    "सामान्य सल्ला: अचूक प्रमाणासाठी माती परीक्षण करा.",
)

val AppStrings.howToGetSoilCard get() = tr(
    "To get a Soil Health Card, ask your Krishi Vigyan Kendra or agriculture office for a soil test, or see soilhealth.dac.gov.in.",
    "मृदा स्वास्थ्य कार्ड के लिए कृषि विज्ञान केंद्र या कृषि कार्यालय में मिट्टी की जाँच कराएँ, या soilhealth.dac.gov.in देखें।",
    "मृदा आरोग्य पत्रिकेसाठी कृषी विज्ञान केंद्र किंवा कृषी कार्यालयात माती परीक्षण करा, किंवा soilhealth.dac.gov.in पाहा.",
)

fun AppStrings.nameFor(crop: Crop): String = tr(crop.en, crop.hi, crop.mr)

fun AppStrings.nameFor(rating: Rating): String = when (rating) {
    Rating.LOW -> tr("low", "कम", "कमी")
    Rating.MEDIUM -> tr("medium", "मध्यम", "मध्यम")
    Rating.HIGH -> tr("high", "अधिक", "जास्त")
}

/** One dose with what to buy, when to give it and who says so. */
fun AppStrings.doseText(dose: FertilizerDose): String {
    val extra = listOfNotNull(
        when (dose.kind) {
            DoseKind.ALL -> null
            DoseKind.HYBRID -> tr("hybrid", "हाइब्रिड", "संकरित")
            DoseKind.VARIETY -> tr("ordinary variety", "साधारण किस्म", "साधे वाण")
            DoseKind.SHORT_VARIETY -> tr("short-duration variety", "कम दिन वाली किस्म", "कमी कालावधीचे वाण")
            DoseKind.LONG_VARIETY -> tr("long-duration variety", "लंबे दिन वाली किस्म", "जास्त कालावधीचे वाण")
            DoseKind.SMALL_ONION -> tr("small onion", "छोटा प्याज", "छोटा कांदा")
            DoseKind.COMMON_ONION -> tr("big onion", "बड़ा प्याज", "मोठा कांदा")
        },
        when (dose.water) {
            DoseWater.ANY -> null
            DoseWater.IRRIGATED -> tr("with irrigation", "सिंचित", "बागायती")
            DoseWater.RAINFED -> tr("rain-fed", "बारानी", "जिरायती")
        },
    )
    val name = nameFor(dose.crop) + if (extra.isEmpty()) "" else extra.joinToString(", ", " (", ")")
    val n = dose.nitrogenPerAcre.roundToInt()
    val p = dose.phosphatePerAcre.roundToInt()
    val k = dose.potashPerAcre.roundToInt()
    val bags = FertilizerTable.bagsFor(dose)
    val buy = listOf(
        tr("urea", "यूरिया", "युरिया") to bags.urea,
        tr("DAP", "डीएपी", "डीएपी") to bags.dap,
        tr("SSP", "एसएसपी", "एसएसपी") to bags.ssp,
        tr("MOP", "एमओपी", "एमओपी") to bags.mop,
    ).filter { it.second >= 0.5f }.joinToString(", ") { (what, kg) -> "$what ${kg.roundToInt()} " + tr("kg", "किलो", "किलो") }
    return listOfNotNull(
        tr(
            "$name, per acre: nitrogen $n kg, phosphate $p kg, potash $k kg.",
            "$name, प्रति एकड़: नाइट्रोजन $n किलो, फॉस्फेट $p किलो, पोटाश $k किलो।",
            "$name, प्रति एकर: नत्र $n किलो, स्फुरद $p किलो, पालाश $k किलो.",
        ),
        tr("That is about $buy.", "यानी लगभग $buy।", "म्हणजे सुमारे $buy."),
        whenToGive(dose),
        tr("Source: ${dose.source}", "स्रोत: ${dose.source}", "स्रोत: ${dose.source}"),
    ).joinToString(" ")
}

private fun AppStrings.whenToGive(dose: FertilizerDose): String? {
    if (dose.inFourStages) {
        return tr(
            "Give nitrogen and potash in 4 equal parts: at planting, tillering, panicle start and heading.",
            "नाइट्रोजन और पोटाश 4 बराबर हिस्सों में दें: रोपाई, कल्ले निकलते समय, बाली बनते समय और बाली निकलते समय।",
            "नत्र आणि पालाश 4 समान भागांत द्या: लावणी, फुटवे, लोंबी तयार होताना आणि लोंबी बाहेर पडताना.",
        )
    }
    if (dose.nitrogenParts.isEmpty()) return null
    if (dose.nitrogenParts.size == 1) {
        return tr("Give all of it at sowing.", "पूरी मात्रा बुवाई के समय दें।", "पूर्ण मात्रा पेरणीच्या वेळी द्या.")
    }
    val parts = dose.nitrogenParts.joinToString(", ") { part ->
        val time = when (part.daysAfterSowing) {
            null -> tr("at flowering", "फूल आने पर", "फुलोऱ्यात")
            0 -> tr("at sowing", "बुवाई पर", "पेरणीवेळी")
            else -> tr("after ${part.daysAfterSowing} days", "${part.daysAfterSowing} दिन बाद", "${part.daysAfterSowing} दिवसांनी")
        }
        "${part.percent}% $time"
    }
    return tr("Give the nitrogen in parts: $parts.", "नाइट्रोजन हिस्सों में दें: $parts।", "नत्र भागांत द्या: $parts.")
}

private fun AppStrings.cardText(card: FertilizerRecommendation.FromCard): String {
    val date = card.testedOn?.format(DateTimeFormatter.ofPattern("dd-MM-yyyy"))
    val low = card.ratings.filterValues { it == Rating.LOW }.keys.joinToString(", ") { nameFor(it) }
    return listOfNotNull(
        if (date != null) {
            tr("Based on your Soil Health Card dated $date.", "आपके $date के मृदा स्वास्थ्य कार्ड के आधार पर।", "तुमच्या $date च्या मृदा आरोग्य पत्रिकेनुसार.")
        } else {
            tr("Based on your Soil Health Card.", "आपके मृदा स्वास्थ्य कार्ड के आधार पर।", "तुमच्या मृदा आरोग्य पत्रिकेनुसार.")
        },
        if (card.cardIsOld) {
            tr("The card is more than 3 years old. Get a new soil test.", "कार्ड 3 साल से पुराना है। मिट्टी की नई जाँच कराएँ।", "पत्रिका 3 वर्षांपेक्षा जुनी आहे. नवीन माती परीक्षण करा.")
        } else {
            null
        },
        card.ratings.entries.joinToString(", ", postfix = tr(".", "।", ".")) { (nutrient, rating) -> "${nameFor(nutrient)}: ${nameFor(rating)}" },
        if (low.isNotEmpty()) {
            tr(
                "Do not skip $low. Ask your Krishi Vigyan Kendra how much extra to give.",
                "$low देना न छोड़ें। कितना ज़्यादा देना है, कृषि विज्ञान केंद्र से पूछें।",
                "$low देणे टाळू नका. किती जास्त द्यायचे ते कृषी विज्ञान केंद्रात विचारा.",
            )
        } else {
            null
        },
        if (card.doses.isNotEmpty()) tr("General dose for your crop:", "आपकी फसल की सामान्य मात्रा:", "तुमच्या पिकाची सामान्य मात्रा:") else null,
    ).plus(card.doses.map(::doseText)).joinToString("\n")
}
