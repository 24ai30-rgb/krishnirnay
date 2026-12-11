package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.diary.Diary
import com.krishinirnay.core.diary.DiaryEntry
import com.krishinirnay.core.diary.DiaryKind
import com.krishinirnay.core.explain.sayWhatToDo
import com.krishinirnay.core.loss.PhotoStep
import com.krishinirnay.core.pump.StopReason
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val AppStrings.diaryTitle get() = tr("Farm diary", "खेत की डायरी", "शेतीची डायरी")
val AppStrings.diaryIntro get() = tr(
    "The app notes advice, waterings, photo checks, storms and sensor values by itself. You add sprays and fertilizer.",
    "ऐप सलाह, सिंचाई, फोटो जाँच, आंधी और सेंसर के आँकड़े खुद लिखता है। छिड़काव और खाद आप लिखें।",
    "सल्ला, सिंचन, फोटो तपासणी, वादळ आणि सेन्सरचे आकडे अ‍ॅप स्वतः लिहिते. फवारणी आणि खत तुम्ही लिहा.",
)
val AppStrings.diaryEmpty get() = tr("Nothing noted yet.", "अभी कुछ लिखा नहीं है।", "अजून काही लिहिलेले नाही.")
val AppStrings.diaryReport get() = tr("Make season report (PDF)", "मौसम की रिपोर्ट बनाएँ (PDF)", "हंगामाचा अहवाल बनवा (PDF)")
val AppStrings.diaryReportWhy get() = tr(
    "Show it at the bank for a loan or with a crop insurance claim.",
    "इसे बैंक में कर्ज़ के लिए या फसल बीमा के दावे में दिखाएँ।",
    "हा बँकेत कर्जासाठी किंवा पीक विम्याच्या दाव्यासोबत दाखवा.",
)
val AppStrings.diaryReportFailed get() = tr("The report could not be made. Try again.", "रिपोर्ट नहीं बनी। फिर कोशिश करें।", "अहवाल बनला नाही. पुन्हा प्रयत्न करा.")
val AppStrings.delete get() = tr("Remove", "हटाएँ", "काढा")
val AppStrings.save get() = tr("Save", "सेव करें", "सेव्ह करा")

/** Button and dialog title for the three things the farmer writes down. */
fun AppStrings.addText(kind: DiaryKind): String = when (kind) {
    DiaryKind.SPRAY -> tr("Add spray", "छिड़काव लिखें", "फवारणी लिहा")
    DiaryKind.FERTILIZER -> tr("Add fertilizer", "खाद लिखें", "खत लिहा")
    else -> tr("Add note", "नोट लिखें", "नोंद लिहा")
}
fun AppStrings.addHint(kind: DiaryKind): String = when (kind) {
    DiaryKind.SPRAY -> tr("What did you spray, and how much?", "क्या छिड़का, और कितना?", "काय फवारले, आणि किती?")
    DiaryKind.FERTILIZER -> tr("Which fertilizer, and how much?", "कौन सी खाद, और कितनी?", "कोणते खत, आणि किती?")
    else -> tr("What happened?", "क्या हुआ?", "काय झाले?")
}

fun AppStrings.diaryTitle(entry: DiaryEntry): String = when (entry.kind) {
    DiaryKind.DECISION -> tr("Advice", "सलाह", "सल्ला")
    DiaryKind.WATERING -> tr("Watered", "पानी दिया", "पाणी दिले")
    DiaryKind.SPRAY -> tr("Spray", "छिड़काव", "फवारणी")
    DiaryKind.FERTILIZER -> tr("Fertilizer", "खाद", "खत")
    DiaryKind.LEAF -> tr("Leaf check", "पत्ती की जाँच", "पानाची तपासणी")
    DiaryKind.PEST -> tr("Pest check", "कीट की जाँच", "कीड तपासणी")
    DiaryKind.DAMAGE -> tr("Crop damage photo", "फसल नुकसान की फोटो", "पीक नुकसानीचा फोटो")
    DiaryKind.SENSOR -> tr("Sensor values", "सेंसर के आँकड़े", "सेन्सरचे आकडे")
    DiaryKind.WEATHER -> if (entry.code == Diary.STORM) tr("Storm", "आंधी-तूफ़ान", "वादळ") else tr("Heavy rain", "भारी बारिश", "मुसळधार पाऊस")
    DiaryKind.SOIL_CARD -> tr("Soil Health Card", "मृदा स्वास्थ्य कार्ड", "मृदा आरोग्य पत्रिका")
    DiaryKind.NOTE -> tr("Note", "नोट", "नोंद")
}

/** Blank when the title already says it all. */
fun AppStrings.diaryDetail(entry: DiaryEntry): String = when (entry.kind) {
    DiaryKind.DECISION -> sayWhatToDo(AuditMapper.recommendationOf(entry.code))
    DiaryKind.WATERING -> listOfNotNull(
        entry.hours?.let { numberText(it).let { h -> tr("Pump ran $h hours", "पंप $h घंटे चला", "पंप $h तास चालला") } } ?: tr("Noted by the farmer", "किसान ने लिखा", "शेतकऱ्याने नोंदवले"),
        entry.litres?.let(::litresText),
        StopReason.entries.firstOrNull { it.name == entry.code }?.let(::stopText),
    ).joinToString(" · ")
    DiaryKind.LEAF -> listOfNotNull(diaryName(entry), entry.sure?.let { sureText((it * 100).roundToInt()) }).joinToString(" · ")
    DiaryKind.PEST -> listOfNotNull(diaryName(entry), entry.sure?.takeIf { entry.code.isNotBlank() }?.let { sureText((it * 100).roundToInt()) }).joinToString(" · ")
    DiaryKind.DAMAGE -> listOfNotNull(PhotoStep.entries.firstOrNull { it.name == entry.code }?.let(::photoStepText), entry.note.ifBlank { null }).joinToString(" · ")
    DiaryKind.SENSOR -> listOfNotNull(
        entry.moisturePct?.let { tr("Soil water", "मिट्टी में पानी", "जमिनीतील पाणी") + " ${it.roundToInt()}%" },
        entry.temperatureC?.let { "${it.roundToInt()} °C" },
        entry.humidityPct?.let { tr("Air humidity", "हवा में नमी", "हवेतील आर्द्रता") + " ${it.roundToInt()}%" },
    ).joinToString(" · ")
    DiaryKind.WEATHER -> listOfNotNull(entry.rainMm?.let { "${it.roundToInt()} mm" }, tr("from the weather service", "मौसम सेवा से", "हवामान सेवेकडून")).joinToString(" · ")
    DiaryKind.SPRAY, DiaryKind.FERTILIZER, DiaryKind.SOIL_CARD, DiaryKind.NOTE -> entry.note
}

private fun AppStrings.diaryName(entry: DiaryEntry): String = when {
    entry.code.isBlank() -> tr("No pest found", "कोई कीट नहीं मिला", "कीड आढळली नाही")
    entry.kind == DiaryKind.PEST -> pestName(entry.code)
    else -> diseaseName(entry.code)
}

/** "GPS 16.70499, 74.24329"; for photos without a place it says so. Null for entries that never have one. */
fun AppStrings.placeText(entry: DiaryEntry): String? = when {
    entry.latitude != null && entry.longitude != null -> "GPS %.5f, %.5f".format(Locale.US, entry.latitude, entry.longitude)
    entry.kind == DiaryKind.DAMAGE -> tr("Place not recorded", "जगह दर्ज नहीं हुई", "ठिकाण नोंदले नाही")
    else -> null
}

fun AppStrings.dayText(day: LocalDate): String = day.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))

/** 2 instead of 2.0, but 2.5 stays. */
fun numberText(value: Float): String = "%.1f".format(Locale.US, value).removeSuffix(".0")
