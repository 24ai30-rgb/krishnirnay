package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.model.RiskLevel

val AppStrings.photoTooDark get() = tr(
    "This photo is too dark. Take it in daylight, with the sun behind you.",
    "यह फोटो बहुत अंधेरी है। दिन की रोशनी में लें, सूरज आपकी पीठ की ओर हो।",
    "हा फोटो खूप अंधारा आहे. दिवसाच्या उजेडात घ्या, सूर्य तुमच्या पाठीमागे असू द्या.",
)
val AppStrings.photoBlurry get() = tr(
    "This photo is blurred. Hold the phone still, tap the leaf on the screen, then take it.",
    "यह फोटो धुंधली है। फ़ोन स्थिर रखें, स्क्रीन पर पत्ती को छुएँ, फिर फोटो लें।",
    "हा फोटो अस्पष्ट आहे. फोन स्थिर धरा, स्क्रीनवर पानाला स्पर्श करा, मग फोटो घ्या.",
)
val AppStrings.photoTooSmall get() = tr(
    "This photo is too small. Take a new one with the camera instead of a forwarded picture.",
    "यह फोटो बहुत छोटी है। आगे भेजी हुई तस्वीर की जगह कैमरे से नई फोटो लें।",
    "हा फोटो खूप लहान आहे. फॉरवर्ड केलेल्या चित्राऐवजी कॅमेऱ्याने नवीन फोटो घ्या.",
)
val AppStrings.photoCloseCall get() = tr(
    "Not sure. It may be one of these. Show it to an expert before you spray.",
    "पक्का नहीं है। इनमें से कोई एक हो सकता है। छिड़काव से पहले विशेषज्ञ को दिखाएँ।",
    "खात्री नाही. यांपैकी एक असू शकते. फवारणीपूर्वी तज्ज्ञांना दाखवा.",
)
val AppStrings.photoCropNotCovered get() = tr(
    "Not sure. The app cannot check this crop yet. Check with NPSS or call 155261.",
    "पक्का नहीं है। ऐप अभी इस फसल की जाँच नहीं कर सकता। NPSS में देखें या 155261 पर कॉल करें।",
    "खात्री नाही. अ‍ॅप अजून या पिकाची तपासणी करू शकत नाही. NPSS वर पहा किंवा 155261 वर कॉल करा.",
)
val AppStrings.photoUnknownPest get() = tr(
    "There may be an insect here, but the app is not sure which one. Check with NPSS or call 155261.",
    "यहाँ कीड़ा हो सकता है, पर कौन सा है यह पक्का नहीं। NPSS में देखें या 155261 पर कॉल करें।",
    "येथे कीड असू शकते, पण कोणती हे नक्की नाही. NPSS वर पहा किंवा 155261 वर कॉल करा.",
)

val AppStrings.scanLeafTitle get() = tr("Check a leaf", "पत्ती की जाँच करें", "पानाची तपासणी करा")
val AppStrings.scanLeafHint get() = tr("One leaf, close, in daylight", "एक पत्ती, पास से, दिन की रोशनी में", "एक पान, जवळून, दिवसाच्या उजेडात")
val AppStrings.scanPestTitle get() = tr("Find the pest", "कीट पहचानें", "कीड ओळखा")
val AppStrings.scanPestHint get() = tr("Insect on the plant, close, in daylight", "पौधे पर कीड़ा, पास से, दिन की रोशनी में", "रोपावरील कीड, जवळून, दिवसाच्या उजेडात")
val AppStrings.takePhoto get() = tr("Take photo", "फोटो लें", "फोटो घ्या")
val AppStrings.choosePhoto get() = tr("Choose photo", "फोटो चुनें", "फोटो निवडा")
val AppStrings.otherCrop get() = tr("Other crop", "दूसरी फसल", "दुसरे पीक")
val AppStrings.checkingPhoto get() = tr("Checking the photo...", "फोटो की जाँच हो रही है...", "फोटो तपासत आहे...")
val AppStrings.noCamera get() = tr("No camera app found. Choose a photo instead.", "कैमरा ऐप नहीं मिला। फोटो चुनें।", "कॅमेरा अ‍ॅप सापडले नाही. फोटो निवडा.")
val AppStrings.scanFailed get() = tr(
    "The photo could not be checked. Check the connection and try again.",
    "फोटो की जाँच नहीं हो सकी। कनेक्शन देखें और फिर कोशिश करें।",
    "फोटो तपासता आला नाही. कनेक्शन पहा आणि पुन्हा प्रयत्न करा.",
)
val AppStrings.photoUnreadable get() = tr("This photo could not be opened. Choose another one.", "यह फोटो खुल नहीं सकी। दूसरी चुनें।", "हा फोटो उघडता आला नाही. दुसरा निवडा.")
fun AppStrings.sureText(pct: Int) = tr("The app is $pct% sure", "ऐप को $pct% भरोसा है", "अ‍ॅपला $pct% खात्री आहे")
val AppStrings.noPestFound get() = tr("No pest found in this photo", "इस फोटो में कीट नहीं मिला", "या फोटोत कीड आढळली नाही")

val AppStrings.confirmBeforeSpraying get() = tr(
    "This is a computer's guess from one photo. Confirm with an expert before you spray.",
    "यह एक फोटो से कंप्यूटर का अनुमान है। छिड़काव से पहले विशेषज्ञ से पक्का करें।",
    "हा एका फोटोवरून संगणकाचा अंदाज आहे. फवारणीपूर्वी तज्ज्ञांकडून खात्री करा.",
)
val AppStrings.nextStepTitle get() = tr("What to do now", "अब क्या करें", "आता काय करावे")

/** General good practice only. No product and no dose: the app has no cited source for either. */
fun AppStrings.diseaseStep(risk: RiskLevel): String = if (risk == RiskLevel.LOW) {
    tr("The leaf looks healthy. Look at your crop again in a few days.", "पत्ती स्वस्थ दिखती है। कुछ दिन बाद फसल फिर देखें।", "पान निरोगी दिसते. काही दिवसांनी पीक पुन्हा पहा.")
} else {
    tr(
        "Look at the plants around it. Remove badly affected leaves and keep them away from the field.",
        "आसपास के पौधे भी देखें। ज़्यादा खराब पत्तियाँ हटाएँ और खेत से दूर रखें।",
        "आजूबाजूची रोपे पहा. जास्त खराब पाने काढा आणि शेतापासून दूर ठेवा.",
    )
}

fun AppStrings.pestStep(found: Boolean): String = if (found) {
    tr(
        "Look under the leaves and on the plants around it. Count how many plants have it and tell the expert.",
        "पत्तियों के नीचे और आसपास के पौधों पर देखें। गिनें कि कितने पौधों पर है और विशेषज्ञ को बताएँ।",
        "पानांखाली आणि आजूबाजूच्या रोपांवर पहा. किती रोपांवर आहे ते मोजा आणि तज्ज्ञांना सांगा.",
    )
} else {
    tr("Look under the leaves too. Check again in a few days.", "पत्तियों के नीचे भी देखें। कुछ दिन बाद फिर जाँचें।", "पानांखालीही पहा. काही दिवसांनी पुन्हा तपासा.")
}

val AppStrings.demoResults get() = tr("Try it with demo answers", "डेमो जवाब के साथ देखें", "डेमो उत्तरांसह पहा")
val AppStrings.demoSure get() = tr("Sure answer", "पक्का जवाब", "खात्रीचे उत्तर")
val AppStrings.demoNotSure get() = tr("Not sure", "पक्का नहीं", "खात्री नाही")

/** "Tomato — late blight" or the server's "Tomato_late_blight", in the farmer's language. Unknown names stay as they are. */
fun AppStrings.diseaseName(raw: String): String {
    val key = raw.replace(" — ", "_").replace(' ', '_').lowercase()
    val cropPart = key.substringBefore('_')
    val disease = diseases[key.substringAfter('_', "")] ?: return raw.replace('_', ' ')
    val crop = Crop.from(cropPart)?.let(::nameFor) ?: cropPart.replaceFirstChar { it.uppercase() }
    return "$crop: " + tr(disease.first, disease.second, disease.third)
}

/** The farmer's crop in their language; what they typed when the app does not know it. */
fun AppStrings.cropName(typed: String?): String? = typed?.takeIf { it.isNotBlank() }?.let { Crop.from(it)?.let(::nameFor) ?: it }

fun AppStrings.pestName(raw: String): String {
    val pest = pests[raw.replace(' ', '_').lowercase()] ?: return raw.replace('_', ' ').replaceFirstChar { it.uppercase() }
    return tr(pest.first, pest.second, pest.third)
}

private val diseases = mapOf(
    "healthy" to Triple("healthy", "स्वस्थ", "निरोगी"),
    "apple_scab" to Triple("scab", "स्कैब (पपड़ी रोग)", "स्कॅब (खपली रोग)"),
    "black_rot" to Triple("black rot", "काला सड़न", "काळी कूज"),
    "cedar_apple_rust" to Triple("rust", "रतुआ", "तांबेरा"),
    "cercospora_leaf_spot_gray_leaf_spot" to Triple("grey leaf spot", "धूसर पत्ती धब्बा", "करडे पानठिपके"),
    "common_rust" to Triple("rust", "रतुआ", "तांबेरा"),
    "northern_leaf_blight" to Triple("northern leaf blight", "उत्तरी पत्ती झुलसा", "पानावरील करपा"),
    "bacterial_spot" to Triple("bacterial spot", "जीवाणु धब्बा", "जिवाणूजन्य ठिपके"),
    "early_blight" to Triple("early blight", "अगेती झुलसा", "लवकर येणारा करपा"),
    "late_blight" to Triple("late blight", "पछेती झुलसा", "उशिरा येणारा करपा"),
    "leaf_mold" to Triple("leaf mould", "पत्ती फफूंद", "पानावरील बुरशी"),
    "septoria_leaf_spot" to Triple("septoria leaf spot", "सेप्टोरिया पत्ती धब्बा", "सेप्टोरिया पानठिपके"),
    "spider_mites_two-spotted_spider_mite" to Triple("spider mites", "मकड़ी (माइट)", "लाल कोळी"),
    "target_spot" to Triple("target spot", "टारगेट धब्बा", "टार्गेट ठिपके"),
    "tomato_mosaic_virus" to Triple("mosaic virus", "मोज़ेक वायरस", "मोझॅक विषाणू"),
    "tomato_yellow_leaf_curl_virus" to Triple("yellow leaf curl virus", "पीला पत्ती मरोड़ वायरस", "पिवळा पर्णगुच्छ विषाणू"),
    "bacterial_blight" to Triple("bacterial blight", "जीवाणु झुलसा", "जिवाणूजन्य करपा"),
    "frogeye_leaf_spot" to Triple("frogeye leaf spot", "फ्रॉग-आई पत्ती धब्बा", "फ्रॉग-आय पानठिपके"),
    "rust" to Triple("rust", "रतुआ", "तांबेरा"),
    "septoria" to Triple("septoria leaf spot", "सेप्टोरिया पत्ती धब्बा", "सेप्टोरिया पानठिपके"),
    "stripe_rust" to Triple("yellow rust", "पीला रतुआ", "पिवळा तांबेरा"),
)

private val pests = mapOf(
    "aphids" to Triple("Aphids", "माहू (चेपा)", "मावा"),
    "mirid_bug" to Triple("Mirid bug", "मिरिड बग", "मिरिड ढेकूण"),
    "yellow_rice_borer" to Triple("Yellow rice stem borer", "धान का पीला तना छेदक", "भातावरील पिवळा खोडकिडा"),
    "wireworm" to Triple("Wireworm", "वायरवर्म (तार कीड़ा)", "वायरवर्म (तार अळी)"),
    "corn_borer" to Triple("Maize borer", "मक्का छेदक", "मका पोखरणारी अळी"),
    "beet_army_worm" to Triple("Beet armyworm", "चुकंदर की सैनिक इल्ली", "बीटवरील लष्करी अळी"),
    "flea_beetle" to Triple("Flea beetle", "पिस्सू भृंग", "पिसू भुंगेरा"),
    "tarnished_plant_bug" to Triple("Plant bug (Lygus)", "लाइगस बग", "लायगस ढेकूण"),
    "english_grain_aphid" to Triple("Grain aphid", "अनाज का माहू", "धान्यावरील मावा"),
    "army_worm" to Triple("Armyworm", "सैनिक कीट", "लष्करी अळी"),
)
