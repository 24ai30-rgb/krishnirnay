package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.crop.CropStage
import com.krishinirnay.core.crop.SoilType
import com.krishinirnay.core.ml.WaterNeed
import com.krishinirnay.core.ml.WaterOpinion
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.waterbalance.MissingFact

fun AppStrings.nameFor(stage: CropStage): String = tr(stage.en, stage.hi, stage.mr)
fun AppStrings.nameFor(soil: SoilType): String = tr(soil.en, soil.hi, soil.mr)

val AppStrings.whatToCheckLabel get() = tr("What to check", "क्या देखें", "काय तपासावे")
val AppStrings.setDryAndWet get() = tr("Set dry and wet values", "सूखा और गीला मान सेट करें", "कोरडे आणि ओले मूल्य सेट करा")

val AppStrings.noSensorTitle get() = tr("Soil water without a sensor", "बिना सेंसर मिट्टी का पानी", "सेन्सरशिवाय जमिनीतील पाणी")
fun AppStrings.estimateText(pct: Int) = tr(
    "About $pct% of the water your crop can use is left. Worked out from weather, soil and crop.",
    "फसल के काम का लगभग $pct% पानी बचा है। मौसम, मिट्टी और फसल से निकाला गया अनुमान।",
    "पिकाला उपयोगी सुमारे $pct% पाणी शिल्लक आहे. हवामान, माती आणि पिकावरून काढलेला अंदाज.",
)
val AppStrings.wateredToday get() = tr("I watered today", "आज मैंने पानी दिया", "आज मी पाणी दिले")
val AppStrings.wateredTodaySaved get() = tr("Watering saved for today", "आज का पानी लिख लिया", "आजचे पाणी नोंदवले")
val AppStrings.openFarmSetup get() = tr("Open Farm Setup", "खेत सेटअप खोलें", "शेत सेटअप उघडा")

/** What the estimate still needs, said as something the farmer can do. [knownCrop] is true when the crop itself has no water table yet. */
fun AppStrings.missingFactText(missing: MissingFact, knownCrop: Boolean): String = when (missing) {
    MissingFact.CROP -> if (knownCrop) {
        tr(
            "The water estimate is not available for this crop yet. Feel the soil with your hand before watering.",
            "इस फसल के लिए पानी का अनुमान अभी उपलब्ध नहीं है। पानी देने से पहले हाथ से मिट्टी देखें।",
            "या पिकासाठी पाण्याचा अंदाज अजून उपलब्ध नाही. पाणी देण्यापूर्वी हाताने माती तपासा.",
        )
    } else {
        tr("Tell the app your crop.", "ऐप को अपनी फसल बताएँ।", "अ‍ॅपला तुमचे पीक सांगा.")
    }
    MissingFact.CROP_STAGE -> tr(
        "Tell the app how big the crop is, or the day you sowed it.",
        "बताएँ कि फसल कितनी बड़ी है, या किस दिन बोई थी।",
        "पीक किती मोठे आहे किंवा कोणत्या दिवशी पेरले ते सांगा.",
    )
    MissingFact.SOIL -> tr("Tell the app your soil type.", "ऐप को मिट्टी का प्रकार बताएँ।", "अ‍ॅपला मातीचा प्रकार सांगा.")
    MissingFact.WEATHER -> tr(
        "The app needs the weather of the last days. Connect to the internet once and set your village.",
        "ऐप को पिछले दिनों का मौसम चाहिए। एक बार इंटरनेट चालू करें और अपना गाँव भरें।",
        "अ‍ॅपला मागील दिवसांचे हवामान हवे आहे. एकदा इंटरनेट चालू करा आणि तुमचे गाव भरा.",
    )
    MissingFact.LAST_WATERING -> tr(
        "The app does not know when you last watered. Tap the button on the day you water the field.",
        "ऐप को पता नहीं कि पानी कब दिया था। जिस दिन पानी दें, उस दिन नीचे का बटन दबाएँ।",
        "पाणी कधी दिले हे अ‍ॅपला माहीत नाही. ज्या दिवशी पाणी द्याल त्या दिवशी खालील बटण दाबा.",
    )
}

/** Demo buttons that break the simulated sensor on purpose. */
fun AppStrings.demoFaultLabel(fault: SensorFault): String = when (fault) {
    SensorFault.OUT_OF_RANGE -> tr("Break sensor: impossible value", "सेंसर खराब करें: असंभव मान", "सेन्सर बिघडवा: अशक्य मूल्य")
    SensorFault.STUCK -> tr("Break sensor: stuck for hours", "सेंसर खराब करें: घंटों एक ही मान", "सेन्सर बिघडवा: अनेक तास एकच मूल्य")
    SensorFault.IMPOSSIBLE_JUMP -> tr("Break sensor: sudden jump", "सेंसर खराब करें: अचानक बदलाव", "सेन्सर बिघडवा: अचानक बदल")
    SensorFault.OFFLINE_TOO_LONG -> tr("Break sensor: silent for long", "सेंसर खराब करें: बहुत देर से बंद", "सेन्सर बिघडवा: बराच वेळ बंद")
}
val AppStrings.demoFaultsTitle get() = tr("Sensor faults", "सेंसर की खराबी", "सेन्सरमधील बिघाड")

val AppStrings.secondOpinionTitle get() = tr("Second opinion (test model)", "दूसरी राय (परीक्षण मॉडल)", "दुसरे मत (चाचणी मॉडेल)")
fun AppStrings.secondOpinionText(opinion: WaterOpinion): String {
    val pct = (opinion.confidence * 100).toInt()
    return when (opinion.need) {
        WaterNeed.NEEDS_WATER -> tr("It says: the crop needs water ($pct% sure).", "यह कहता है: फसल को पानी चाहिए ($pct% यकीन)।", "ते सांगते: पिकाला पाणी हवे आहे ($pct% खात्री).")
        WaterNeed.NO_WATER_NEEDED -> tr("It says: no water needed ($pct% sure).", "यह कहता है: पानी की ज़रूरत नहीं ($pct% यकीन)।", "ते सांगते: पाण्याची गरज नाही ($pct% खात्री).")
        WaterNeed.BORDERLINE -> tr("It says: not clear, close to the limit ($pct% sure).", "यह कहता है: साफ़ नहीं, सीमा के पास ($pct% यकीन)।", "ते सांगते: स्पष्ट नाही, मर्यादेजवळ ($pct% खात्री).")
    }
}
val AppStrings.secondOpinionNote get() = tr(
    "This small model runs on your phone without internet. It learned from practice data, not real fields, so today's decision does not use it.",
    "यह छोटा मॉडल बिना इंटरनेट आपके फ़ोन पर चलता है। यह असली खेतों से नहीं, अभ्यास के आँकड़ों से सीखा है, इसलिए आज का फ़ैसला इससे नहीं लिया जाता।",
    "हे छोटे मॉडेल इंटरनेटशिवाय तुमच्या फोनवर चालते. ते खऱ्या शेतातून नव्हे तर सरावाच्या माहितीतून शिकले आहे, म्हणून आजचा निर्णय त्यावरून घेतला जात नाही.",
)

val AppStrings.insightsTitle get() = tr("Why this advice", "यह सलाह क्यों", "हा सल्ला का")
val AppStrings.insightsWhyLabel get() = tr("What the app looked at", "ऐप ने क्या देखा", "अ‍ॅपने काय पाहिले")
fun AppStrings.confidenceText(pct: Int) = tr("$pct% sure", "$pct% यकीन", "$pct% खात्री")
val AppStrings.aiRephrasedNote get() = tr(
    "Said in other words by AI. The decision is the same.",
    "AI ने दूसरे शब्दों में कहा। फ़ैसला वही है।",
    "AI ने वेगळ्या शब्दांत सांगितले. निर्णय तोच आहे.",
)
val AppStrings.tryWhatIf get() = tr("Try: what if I wait?", "आज़माएँ: अगर मैं रुकूँ तो?", "करून पाहा: मी थांबलो तर?")
val AppStrings.noReadingYet get() = tr("No reading from the device yet", "उपकरण से अभी कोई जानकारी नहीं", "उपकरणाकडून अजून माहिती नाही")
val AppStrings.historyCharts get() = tr("Sensor history charts", "सेंसर के पुराने चार्ट", "सेन्सरचे मागील चार्ट")
fun AppStrings.weatherSourceText(source: String) = tr("Weather from $source", "मौसम की जानकारी: $source", "हवामान माहिती: $source")
