package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem

val AppStrings.dataSourceEstimated get() = tr("Estimated", "अनुमान", "अंदाज")

val AppStrings.recommendationSkipIrrigationRain get() = tr(
    "Do not water today. Rain is expected soon.",
    "आज पानी न दें। जल्द बारिश की संभावना है।",
    "आज पाणी देऊ नका. लवकरच पावसाची शक्यता आहे.",
)
val AppStrings.recommendationNoIrrigationNeeded get() = tr(
    "The soil has enough water. No watering needed today.",
    "मिट्टी में पर्याप्त पानी है। आज पानी देने की ज़रूरत नहीं।",
    "जमिनीत पुरेसे पाणी आहे. आज पाणी देण्याची गरज नाही.",
)
val AppStrings.reasonEstimatedMoistureTemplate get() = tr(
    "Estimated soil water is %.0f%% (%s risk). It is worked out from weather, soil and crop, not measured",
    "मिट्टी में पानी का अनुमान %.0f%% है (%s जोखिम)। यह मौसम, मिट्टी और फसल से निकाला गया है, मापा नहीं गया",
    "जमिनीतील पाण्याचा अंदाज %.0f%% आहे (%s धोका). हा हवामान, माती आणि पिकावरून काढला आहे, मोजलेला नाही",
)
val AppStrings.reasonMoistureNotKnown get() = tr(
    "Soil water is not known right now",
    "मिट्टी में कितना पानी है, यह अभी पता नहीं है",
    "जमिनीत किती पाणी आहे हे सध्या माहीत नाही",
)
val AppStrings.reasonStormExpected get() = tr(
    "Thunderstorm expected. Stay out of the field",
    "आंधी-तूफ़ान की संभावना है। खेत से दूर रहें",
    "वादळाची शक्यता आहे. शेतात जाऊ नका",
)

val AppStrings.sensorProblemTitle get() = tr("Sensor problem", "सेंसर में समस्या", "सेन्सरमध्ये अडचण")

fun AppStrings.nameFor(sensor: SensorKind): String = when (sensor) {
    SensorKind.SOIL_MOISTURE -> tr("soil sensor", "मिट्टी का सेंसर", "मातीचा सेन्सर")
    SensorKind.TEMPERATURE -> tr("temperature sensor", "तापमान सेंसर", "तापमान सेन्सर")
    SensorKind.HUMIDITY -> tr("humidity sensor", "नमी सेंसर", "आर्द्रता सेन्सर")
    SensorKind.DEVICE -> tr("field device", "खेत का उपकरण", "शेतातील उपकरण")
}

/** What is wrong, in one sentence without a full stop (reasons are joined by the caller). */
fun AppStrings.sensorProblemText(problem: SensorProblem): String {
    val name = nameFor(problem.sensor)
    return when (problem.fault) {
        SensorFault.OUT_OF_RANGE -> tr(
            "Sensor problem: the $name shows a value that is not possible, so it is not used",
            "सेंसर में समस्या: $name – असंभव मान दिख रहा है, इसलिए इसे नहीं लिया गया",
            "सेन्सरमध्ये अडचण: $name – अशक्य मूल्य दिसत आहे, म्हणून ते वापरलेले नाही",
        )
        SensorFault.STUCK -> tr(
            "Sensor problem: the $name has shown the same value for many hours, so it is not used",
            "सेंसर में समस्या: $name – कई घंटों से एक ही मान आ रहा है, इसलिए इसे नहीं लिया गया",
            "सेन्सरमध्ये अडचण: $name – अनेक तासांपासून एकच मूल्य येत आहे, म्हणून ते वापरलेले नाही",
        )
        SensorFault.IMPOSSIBLE_JUMP -> tr(
            "Sensor problem: the $name changed too much too fast, so it is not used",
            "सेंसर में समस्या: $name – मान अचानक बहुत बदल गया, इसलिए इसे नहीं लिया गया",
            "सेन्सरमध्ये अडचण: $name – मूल्य अचानक खूप बदलले, म्हणून ते वापरलेले नाही",
        )
        SensorFault.OFFLINE_TOO_LONG -> tr(
            "Sensor problem: no data from the $name for a long time, so old values are not used",
            "सेंसर में समस्या: $name – बहुत देर से जानकारी नहीं आई, इसलिए पुराने मान नहीं लिए गए",
            "सेन्सरमध्ये अडचण: $name – बराच वेळ माहिती आली नाही, म्हणून जुनी मूल्ये वापरलेली नाहीत",
        )
    }
}

/** What the farmer can check, as short steps. */
fun AppStrings.whatToCheck(problem: SensorProblem): String = when (problem.fault) {
    SensorFault.OFFLINE_TOO_LONG -> tr(
        "Check the power and the Wi-Fi of the field device. Press its reset button once.",
        "उपकरण की बिजली और वाई-फ़ाई देखें। रीसेट बटन एक बार दबाएँ।",
        "उपकरणाची वीज आणि वाय-फाय तपासा. रीसेट बटण एकदा दाबा.",
    )
    SensorFault.IMPOSSIBLE_JUMP -> tr(
        "Check that the sensor is still in the soil and the wire is not pulled out.",
        "देखें कि सेंसर मिट्टी में ही है और तार निकला नहीं है।",
        "सेन्सर मातीतच आहे आणि वायर निघालेली नाही हे पाहा.",
    )
    SensorFault.OUT_OF_RANGE -> tr(
        "Check the wire joints. If the soil sensor is fine, set the dry and wet values again.",
        "तार के जोड़ देखें। मिट्टी का सेंसर ठीक हो तो सूखा और गीला मान फिर से सेट करें।",
        "वायरचे जोड तपासा. मातीचा सेन्सर ठीक असेल तर कोरडे आणि ओले मूल्य पुन्हा सेट करा.",
    )
    SensorFault.STUCK -> tr(
        "Take the sensor out, clean and dry it, then put it back. If the value does not change, replace it.",
        "सेंसर निकालें, साफ़ करके सुखाएँ और वापस लगाएँ। मान न बदले तो सेंसर बदलें।",
        "सेन्सर बाहेर काढा, स्वच्छ करून वाळवा आणि परत लावा. मूल्य बदलले नाही तर सेन्सर बदला.",
    )
}

val AppStrings.fieldDeviceTitle get() = tr("Field device", "खेत का यंत्र", "शेतातील उपकरण")
