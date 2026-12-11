package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.data.model.IrrigationMethod

val AppStrings.soilTypeQuestion get() = tr("Which soil do you have?", "आपकी मिट्टी कैसी है?", "तुमची माती कशी आहे?")
val AppStrings.soilFeelHint get() = tr(
    "Red or river soil? Pick what it feels like in your hand.",
    "लाल या नदी की मिट्टी है? हाथ में जैसी लगे, वह चुनें।",
    "लाल किंवा नदीची माती आहे? हातात जशी वाटते ती निवडा.",
)
val AppStrings.cropStageQuestion get() = tr("How is the crop now?", "फसल अभी कैसी है?", "पीक आता कसे आहे?")
val AppStrings.sowingDateLabel get() = tr("Sowing day", "बुवाई का दिन", "पेरणीचा दिवस")
val AppStrings.pickDate get() = tr("Pick the day", "दिन चुनें", "दिवस निवडा")
val AppStrings.clearDate get() = tr("Clear", "हटाएँ", "काढा")
val AppStrings.cropNotKnown get() = tr(
    "The app does not know this crop yet. Scans and water estimates will not work for it.",
    "ऐप इस फसल को अभी नहीं जानता। इसके लिए फोटो जाँच और पानी का अनुमान काम नहीं करेंगे।",
    "अ‍ॅपला हे पीक अजून माहीत नाही. यासाठी फोटो तपासणी आणि पाण्याचा अंदाज चालणार नाही.",
)

val AppStrings.pumpSection get() = tr("Pump and watering habit", "पंप और पानी देने की आदत", "पंप आणि पाणी देण्याची सवय")
val AppStrings.pumpSectionHint get() = tr(
    "Used to work out how much water and money you save. Fill what you know.",
    "इससे पता चलता है कि कितना पानी और पैसा बचा। जो पता हो वह भरें।",
    "यावरून किती पाणी आणि पैसे वाचले हे काढले जाते. जे माहीत आहे ते भरा.",
)
val AppStrings.pumpHpLabel get() = tr("Pump power (HP)", "पंप की ताकत (HP)", "पंपाची शक्ती (HP)")
val AppStrings.pumpFlowLabel get() = tr("Water per hour (litres)", "एक घंटे में पानी (लीटर)", "एका तासात पाणी (लिटर)")
val AppStrings.waterEveryLabel get() = tr("You usually water every ... days", "आम तौर पर कितने दिन में पानी देते हैं", "साधारणपणे किती दिवसांनी पाणी देता")
val AppStrings.waterHoursLabel get() = tr("Hours each time", "हर बार कितने घंटे", "प्रत्येक वेळी किती तास")
val AppStrings.tariffLabel get() = tr("Electricity price (Rs per unit)", "बिजली का दाम (रु. प्रति यूनिट)", "विजेचा दर (रु. प्रति युनिट)")
val AppStrings.tariffHint get() = tr(
    "See your electricity bill. The app never guesses this.",
    "अपने बिजली बिल में देखें। ऐप इसका अंदाज़ा नहीं लगाता।",
    "तुमच्या वीज बिलात पाहा. अ‍ॅप याचा अंदाज लावत नाही.",
)

val AppStrings.calibrationTitle get() = tr("Set the soil sensor", "मिट्टी का सेंसर सेट करें", "मातीचा सेन्सर सेट करा")
val AppStrings.calibrationIntro get() = tr(
    "Do these two steps once. Then the sensor can show the right value.",
    "ये दो काम एक बार करें। फिर सेंसर सही मान दिखाएगा।",
    "ही दोन कामे एकदा करा. मग सेन्सर योग्य मूल्य दाखवेल.",
)
val AppStrings.calibrationDryStep get() = tr(
    "1. Clean the sensor and hold it in dry air for one minute. Then save.",
    "1. सेंसर साफ़ करें और एक मिनट सूखी हवा में रखें। फिर सेव करें।",
    "1. सेन्सर स्वच्छ करा आणि एक मिनिट कोरड्या हवेत ठेवा. मग सेव्ह करा.",
)
val AppStrings.calibrationWetStep get() = tr(
    "2. Push it into fully wet soil and wait one minute. Then save.",
    "2. उसे पूरी गीली मिट्टी में डालें और एक मिनट रुकें। फिर सेव करें।",
    "2. तो पूर्ण ओल्या मातीत घाला आणि एक मिनिट थांबा. मग सेव्ह करा.",
)
val AppStrings.saveDry get() = tr("Save dry", "सूखा सेव करें", "कोरडे सेव्ह करा")
val AppStrings.saveWet get() = tr("Save wet", "गीला सेव करें", "ओले सेव्ह करा")
fun AppStrings.sensorSignal(raw: String) = tr("Sensor signal now: $raw", "सेंसर का सिग्नल अभी: $raw", "सेन्सरचा सिग्नल आता: $raw")
fun AppStrings.savedValue(value: String) = tr("Saved: $value", "सेव है: $value", "सेव्ह आहे: $value")
val AppStrings.notSavedYet get() = tr("Not saved yet", "अभी सेव नहीं", "अजून सेव्ह नाही")
val AppStrings.calibrationReady get() = tr("Done. The sensor is ready.", "हो गया। सेंसर तैयार है।", "झाले. सेन्सर तयार आहे.")
val AppStrings.calibrationNeedsDevice get() = tr(
    "The field device is not connected. Switch it on and come back.",
    "खेत का उपकरण जुड़ा नहीं है। उसे चालू करें और वापस आएँ।",
    "शेतातील उपकरण जोडलेले नाही. ते चालू करा आणि परत या.",
)
val AppStrings.calibrationRefused get() = tr(
    "The device did not save it. Try again.",
    "उपकरण ने सेव नहीं किया। फिर कोशिश करें।",
    "उपकरणाने सेव्ह केले नाही. पुन्हा प्रयत्न करा.",
)

fun AppStrings.nameFor(method: IrrigationMethod): String = when (method) {
    IrrigationMethod.RAIN_FED -> farmSetupIrrigationRainFed
    IrrigationMethod.IRRIGATED -> farmSetupIrrigationIrrigated
    IrrigationMethod.DRIP -> farmSetupIrrigationDrip
    IrrigationMethod.SPRINKLER -> farmSetupIrrigationSprinkler
    IrrigationMethod.OTHER -> farmSetupIrrigationOther
}

fun AppStrings.acresText(acres: String): String = tr("$acres acres", "$acres एकड़", "$acres एकर")
