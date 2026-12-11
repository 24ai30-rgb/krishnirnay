package com.krishinirnay.core.diary

import com.krishinirnay.core.crop.SoilType
import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.acresText
import com.krishinirnay.core.designsystem.strings.cropName
import com.krishinirnay.core.designsystem.strings.dateTimeText
import com.krishinirnay.core.designsystem.strings.dayText
import com.krishinirnay.core.designsystem.strings.diaryDetail
import com.krishinirnay.core.designsystem.strings.diaryTitle
import com.krishinirnay.core.designsystem.strings.litresText
import com.krishinirnay.core.designsystem.strings.nameFor
import com.krishinirnay.core.designsystem.strings.numberText
import com.krishinirnay.core.designsystem.strings.placeText
import com.krishinirnay.core.designsystem.strings.tr
import java.time.Instant
import java.time.LocalDate

/** One line of the report, ready to print. */
data class ReportLine(val id: String, val time: String, val title: String, val detail: String, val place: String?, val photo: String?)

/** Everything on the PDF, as text. [ReportPdf] only draws it. */
data class SeasonReport(
    val title: String,
    val period: String,
    val from: LocalDate,
    /** Says what this paper is and is not. Printed on every page. */
    val note: String,
    val demo: Boolean,
    val facts: List<Pair<String, String>>,
    val totals: List<Pair<String, String>>,
    val lines: List<ReportLine>,
)

/** From the sowing day (or the first entry) until now. Empty facts are left out, and unknown amounts are named as unknown. */
fun AppStrings.seasonReport(profile: FarmerProfile, farm: FarmSettings, entries: List<DiaryEntry>, nowMillis: Long, demo: Boolean): SeasonReport {
    val today = Instant.ofEpochMilli(nowMillis).day()
    val from = profile.sowingDate?.day()?.takeIf { it <= today } ?: entries.minOfOrNull { it.atMillis }?.let { Instant.ofEpochMilli(it).day() } ?: today
    val season = entries.filter { Instant.ofEpochMilli(it.atMillis).day() >= from }.sortedBy { it.atMillis }

    val place = profile.farmLocation
    val facts = listOf(
        tr("Farmer", "किसान", "शेतकरी") to profile.name,
        tr("Phone", "फ़ोन", "फोन") to profile.phone,
        tr("Farm", "खेत", "शेत") to listOf(place.village, place.taluka, place.district, place.state).filter { it.isNotBlank() }.joinToString(", ").ifBlank { profile.location },
        tr("Area", "क्षेत्र", "क्षेत्र") to if (profile.farmSizeAcres > 0f) acresText(numberText(profile.farmSizeAcres)) else "",
        tr("Crop", "फसल", "पीक") to listOfNotNull(cropName(profile.primaryCrop), profile.cropVariety.ifBlank { null }).joinToString(", "),
        tr("Sowing day", "बुवाई का दिन", "पेरणीचा दिवस") to (profile.sowingDate?.day()?.let(::dayText) ?: ""),
        tr("Soil", "मिट्टी", "माती") to (SoilType.from(profile.soilType)?.let(::nameFor) ?: profile.soilType),
        tr("Watering", "सिंचाई", "सिंचन") to nameFor(profile.irrigationMethod),
        "AgriStack Farmer ID" to farm.farmerId,
    ).filter { it.second.isNotBlank() }

    val waterings = season.filter { it.kind == DiaryKind.WATERING }
    val litres = waterings.mapNotNull { it.litres }
    val hours = waterings.mapNotNull { it.hours }
    fun count(vararg kinds: DiaryKind) = season.count { it.kind in kinds }.toString()
    fun knownFor(n: Int) = if (n == waterings.size) "" else tr(" (known for $n of ${waterings.size} waterings)", " (${waterings.size} में से $n सिंचाई का पता है)", " (${waterings.size} पैकी $n सिंचनांचे माहीत आहे)")
    val totals = listOfNotNull(
        tr("Waterings", "कितनी बार पानी दिया", "किती वेळा पाणी दिले") to waterings.size.toString(),
        if (litres.isEmpty()) null else tr("Water used", "कुल पानी", "एकूण पाणी") to litresText(litres.sum()) + knownFor(litres.size),
        if (hours.isEmpty()) null else tr("Pump hours", "पंप के घंटे", "पंपाचे तास") to numberText(hours.sum()) + knownFor(hours.size),
        tr("Sprays", "छिड़काव", "फवारण्या") to count(DiaryKind.SPRAY),
        tr("Fertilizer given", "खाद दी", "खत दिले") to count(DiaryKind.FERTILIZER),
        tr("Leaf and pest checks", "पत्ती और कीट की जाँच", "पान आणि कीड तपासणी") to count(DiaryKind.LEAF, DiaryKind.PEST),
        tr("Storms and heavy rain", "आंधी और भारी बारिश", "वादळ आणि मुसळधार पाऊस") to count(DiaryKind.WEATHER),
        tr("Photos of damage", "नुकसान की फोटो", "नुकसानीचे फोटो") to count(DiaryKind.DAMAGE),
    )
    return SeasonReport(
        title = tr("Season report", "मौसम की रिपोर्ट", "हंगामाचा अहवाल"),
        period = "${dayText(from)} – ${dayText(today)}",
        from = from,
        note = tr(
            "Made by the KrishiNirnay app from the farmer's own records. This is not an official certificate.",
            "कृषिनिर्णय ऐप ने किसान के अपने रिकॉर्ड से बनाया। यह सरकारी प्रमाण-पत्र नहीं है।",
            "कृषिनिर्णय अ‍ॅपने शेतकऱ्याच्या स्वतःच्या नोंदींवरून बनवला. हे सरकारी प्रमाणपत्र नाही.",
        ),
        demo = demo,
        facts = facts,
        totals = totals,
        lines = season.map { ReportLine(it.id, dateTimeText(it.atMillis), diaryTitle(it), diaryDetail(it), placeText(it), it.photo) },
    )
}
