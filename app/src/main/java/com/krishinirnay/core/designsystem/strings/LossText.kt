package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.diary.DiaryEntry
import com.krishinirnay.core.loss.LossCase
import com.krishinirnay.core.loss.LossCause
import com.krishinirnay.core.loss.PhotoStep
import java.time.Duration

val AppStrings.lossTitle get() = tr("Report crop damage", "फसल नुकसान बताएँ", "पीक नुकसान कळवा")

/** The rule, plainly. */
val AppStrings.lossRule get() = tr(
    "Insured under PMFBY? Report the damage within 72 hours, or the claim may be rejected.",
    "पीएमएफबीवाई में फसल बीमा है? 72 घंटे के अंदर नुकसान बताएँ, नहीं तो दावा खारिज हो सकता है।",
    "पीएमएफबीवाय पीक विमा आहे? ७२ तासांच्या आत नुकसान कळवा, नाहीतर दावा नाकारला जाऊ शकतो.",
)
val AppStrings.lossPestNote get() = tr(
    "Damage from pests or disease is often not paid for a single field. Call 14447 and ask.",
    "कीट या रोग से नुकसान का पैसा अक्सर एक खेत के लिए नहीं मिलता। 14447 पर फ़ोन करके पूछें।",
    "कीड किंवा रोगामुळे झालेल्या नुकसानीचे पैसे बहुतेकदा एका शेतासाठी मिळत नाहीत. 14447 वर फोन करून विचारा.",
)
fun AppStrings.lossQuestion(cause: LossCause): String = when (cause) {
    LossCause.STORM, LossCause.HAIL -> tr("There was a storm near you. Was your crop damaged?", "आपके पास आंधी-तूफ़ान आया। क्या फसल को नुकसान हुआ?", "तुमच्या जवळ वादळ आले. पिकाचे नुकसान झाले का?")
    LossCause.HEAVY_RAIN -> tr("There was heavy rain near you. Was your crop damaged?", "आपके पास भारी बारिश हुई। क्या फसल को नुकसान हुआ?", "तुमच्या जवळ मुसळधार पाऊस झाला. पिकाचे नुकसान झाले का?")
    else -> tr("The photo check found a serious problem. Was your crop damaged?", "फोटो जाँच में गंभीर समस्या मिली। क्या फसल को नुकसान हुआ?", "फोटो तपासणीत गंभीर समस्या आढळली. पिकाचे नुकसान झाले का?")
}
val AppStrings.lossYes get() = tr("Yes, help me report it", "हाँ, बताने में मदद करें", "हो, कळवायला मदत करा")
val AppStrings.lossNo get() = tr("My crop is fine", "मेरी फसल ठीक है", "माझे पीक ठीक आहे")
val AppStrings.lossStart get() = tr("Start the 72-hour clock", "72 घंटे की घड़ी शुरू करें", "७२ तासांचे घड्याळ सुरू करा")
val AppStrings.lossTimeLeft get() = tr("Time left to report", "बताने के लिए बचा समय", "कळवण्यासाठी उरलेला वेळ")
val AppStrings.lossTimeOver get() = tr(
    "72 hours are over. Still call 14447 now and tell them why it is late.",
    "72 घंटे पूरे हो गए। फिर भी अभी 14447 पर फ़ोन करें और देर की वजह बताएँ।",
    "७२ तास संपले. तरीही आत्ता 14447 वर फोन करा आणि उशिराचे कारण सांगा.",
)
val AppStrings.lossWhen get() = tr("When did it happen?", "नुकसान कब हुआ?", "नुकसान कधी झाले?")

/** Days ago, as offered on the screen. */
fun AppStrings.daysAgoText(days: Int): String = when (days) {
    0 -> tr("Just now", "अभी", "आत्ताच")
    1 -> tr("Yesterday", "कल", "काल")
    2 -> tr("2 days ago", "2 दिन पहले", "2 दिवसांपूर्वी")
    else -> tr("$days days ago or more", "$days दिन या ज़्यादा पहले", "$days दिवस किंवा जास्त आधी")
}
val AppStrings.lossCause get() = tr("What damaged the crop?", "नुकसान किससे हुआ?", "नुकसान कशामुळे झाले?")
fun AppStrings.causeName(cause: LossCause): String = when (cause) {
    LossCause.STORM -> tr("Storm", "आंधी-तूफ़ान", "वादळ")
    LossCause.HAIL -> tr("Hail", "ओले", "गारपीट")
    LossCause.HEAVY_RAIN -> tr("Heavy rain or flood", "भारी बारिश या बाढ़", "मुसळधार पाऊस किंवा पूर")
    LossCause.PEST_DISEASE -> tr("Pest or disease", "कीट या रोग", "कीड किंवा रोग")
    LossCause.OTHER -> tr("Something else", "कुछ और", "दुसरे काही")
}
val AppStrings.lossHowMuch get() = tr("How much of the field?", "खेत का कितना हिस्सा?", "शेताचा किती भाग?")

val AppStrings.lossPhotos get() = tr("Take 3 photos", "3 फोटो लें", "3 फोटो घ्या")
fun AppStrings.photoStepText(step: PhotoStep): String = when (step) {
    PhotoStep.WHOLE_FIELD -> tr("The whole field from one corner", "एक कोने से पूरा खेत", "एका कोपऱ्यातून पूर्ण शेत")
    PhotoStep.CLOSE_UP -> tr("Damaged plants from close", "खराब पौधे पास से", "खराब झालेली झाडे जवळून")
    PhotoStep.LANDMARK -> tr("Something that shows the place: well, house, road", "जगह दिखाने वाली चीज़: कुआँ, घर, सड़क", "ठिकाण दाखवणारी गोष्ट: विहीर, घर, रस्ता")
}
val AppStrings.lossNoPlace get() = tr(
    "Photos are saved without the place. Insurance asks for photos with the place.",
    "फोटो बिना जगह के सेव हो रही हैं। बीमा वाले जगह वाली फोटो माँगते हैं।",
    "फोटो ठिकाणाशिवाय सेव्ह होत आहेत. विमा कंपनी ठिकाण असलेले फोटो मागते.",
)
val AppStrings.addPlace get() = tr("Add the place to my photos", "मेरी फोटो में जगह जोड़ें", "माझ्या फोटोंत ठिकाण जोडा")
val AppStrings.findingPlace get() = tr("Finding the place…", "जगह ढूँढ रहा है…", "ठिकाण शोधत आहे…")

val AppStrings.lossSummary get() = tr("What to tell them", "उन्हें क्या बताना है", "त्यांना काय सांगायचे")
val AppStrings.copyText get() = tr("Copy", "कॉपी करें", "कॉपी करा")
val AppStrings.copied get() = tr("Copied", "कॉपी हो गया", "कॉपी झाले")
val AppStrings.share get() = tr("Share", "भेजें", "पाठवा")
val AppStrings.lossReport get() = tr("Report it now", "अभी बताएँ", "आत्ता कळवा")
val AppStrings.lossDocket get() = tr("Complaint number (if you got one)", "शिकायत नंबर (अगर मिला हो)", "तक्रार क्रमांक (मिळाला असल्यास)")
val AppStrings.lossDone get() = tr("I have reported it", "मैंने बता दिया है", "मी कळवले आहे")
fun AppStrings.lossReportedOn(millis: Long) = dateTimeText(millis).let { tr("Reported on $it.", "$it को बताया।", "$it रोजी कळवले.") }
val AppStrings.lossNew get() = tr("Report new damage", "नया नुकसान बताएँ", "नवीन नुकसान कळवा")
val AppStrings.lossCancel get() = tr("Stop, there is no damage", "रोकें, नुकसान नहीं है", "थांबवा, नुकसान नाही")

/** hh:mm:ss, never below zero. */
fun countdownText(left: Duration): String {
    val seconds = left.seconds.coerceAtLeast(0)
    return "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
}

/** Read out on the phone or pasted into a message. Only what the farmer gave; nothing is filled in by the app. */
fun AppStrings.damageSummary(profile: FarmerProfile, case: LossCase, photos: List<DiaryEntry>): String {
    val place = profile.farmLocation
    val gps = photos.firstOrNull { it.latitude != null }?.let(::placeText)
    fun line(label: String, value: String?) = value?.takeIf { it.isNotBlank() }?.let { "$label: $it" }
    return listOfNotNull(
        tr("Crop damage report", "फसल नुकसान की सूचना", "पीक नुकसानीची सूचना"),
        line(tr("Farmer", "किसान", "शेतकरी"), listOf(profile.name, profile.phone).filter { it.isNotBlank() }.joinToString(", ")),
        line(tr("Farm", "खेत", "शेत"), listOf(place.village, place.taluka, place.district, place.state).filter { it.isNotBlank() }.joinToString(", ").ifBlank { profile.location }),
        line(tr("Crop", "फसल", "पीक"), listOfNotNull(cropName(profile.primaryCrop), profile.farmSizeAcres.takeIf { it > 0f }?.let { acresText(numberText(it)) }).joinToString(", ")),
        line(tr("Damage from", "नुकसान की वजह", "नुकसानीचे कारण"), case.cause?.let(::causeName)),
        line(tr("It happened", "कब हुआ", "कधी झाले"), dateTimeText(case.happenedAtMillis)),
        line(tr("Damaged part (my estimate)", "खराब हिस्सा (मेरा अंदाज़ा)", "खराब भाग (माझा अंदाज)"), case.damagePct?.let { "$it%" }),
        line(tr("Photos", "फोटो", "फोटो"), photos.size.takeIf { it > 0 }?.let { n -> listOfNotNull("$n", gps).joinToString(", ") }),
    ).joinToString("\n")
}

val AppStrings.stormTitle get() = tr("Thunderstorm near you", "आपके पास आंधी-तूफ़ान", "तुमच्या जवळ वादळ")
val AppStrings.stormText get() = tr(
    "Stay out of the field. Switch the pump off.",
    "खेत से दूर रहें। पंप बंद कर दें।",
    "शेतापासून दूर राहा. पंप बंद करा.",
)
