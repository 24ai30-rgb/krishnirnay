package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpRules
import com.krishinirnay.core.pump.PumpRun
import com.krishinirnay.core.pump.PumpView
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.pump.WaitReason
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

val AppStrings.pumpTitle get() = tr("Water pump", "पानी का पंप", "पाण्याचा पंप")
val AppStrings.pumpTurnOn get() = tr("Switch pump ON", "पंप चालू करें", "पंप चालू करा")
val AppStrings.pumpTurnOff get() = tr("Switch pump OFF", "पंप बंद करें", "पंप बंद करा")
val AppStrings.pumpWhenPowerReturns get() = tr("Start when power returns", "बिजली आने पर चालू करें", "वीज आल्यावर चालू करा")
val AppStrings.pumpOpen get() = tr("Open pump control", "पंप कंट्रोल खोलें", "पंप नियंत्रण उघडा")

/** What the pump is doing right now, in one or two short sentences. */
fun AppStrings.pumpStateText(view: PumpView, now: Long = System.currentTimeMillis()): String {
    val pump = view.status
    return when {
        view.link.state == PumpLinkState.NOT_SET_UP -> tr(
            "No pump device found yet. Give the ESP32 power, then join its Wi-Fi \"KrishiNirnay\" or keep this phone's hotspot on. A farm pump must be fitted by a licensed electrician.",
            "अभी कोई पंप उपकरण नहीं मिला। ESP32 को बिजली दें, फिर उसका Wi-Fi \"KrishiNirnay\" जोड़ें या इस फ़ोन का हॉटस्पॉट चालू रखें। खेत का पंप लाइसेंस वाले बिजली मिस्त्री से ही लगवाएँ।",
            "अजून पंप उपकरण सापडले नाही. ESP32 ला वीज द्या, मग त्याचे Wi-Fi \"KrishiNirnay\" जोडा किंवा या फोनचा हॉटस्पॉट चालू ठेवा. शेतातील पंप परवानाधारक इलेक्ट्रिशियनकडूनच बसवून घ्या.",
        )
        view.link.state == PumpLinkState.CONNECTING -> tr("Connecting to the pump…", "पंप से जुड़ रहा है…", "पंपाशी जोडत आहे…")
        view.link.state == PumpLinkState.NO_INTERNET -> tr(
            "This phone has no internet. Switch the pump by hand at the starter.",
            "इस फ़ोन में इंटरनेट नहीं है। पंप को स्टार्टर से हाथ से चलाएँ या बंद करें।",
            "या फोनमध्ये इंटरनेट नाही. पंप स्टार्टरवरून हाताने चालू किंवा बंद करा.",
        )
        pump.commandOn && pump.waitForPower && !pump.running -> tr(
            "Waiting for power. The pump starts by itself when the power comes back.",
            "बिजली का इंतज़ार है। बिजली आते ही पंप अपने आप चालू होगा।",
            "विजेची वाट पाहत आहे. वीज येताच पंप आपोआप चालू होईल.",
        )
        pump.lastSeen == null -> tr(
            "The pump device has not answered yet. Check its power and Wi-Fi.",
            "पंप के उपकरण ने अभी तक जवाब नहीं दिया। उसकी बिजली और वाई-फ़ाई देखें।",
            "पंपाच्या उपकरणाने अजून उत्तर दिलेले नाही. त्याची वीज आणि वाय-फाय पाहा.",
        )
        PumpRules.isSilent(pump, now) -> tr(
            "The pump device does not answer. Look at the pump yourself and check power and Wi-Fi.",
            "पंप का उपकरण जवाब नहीं दे रहा। पंप को खुद जाकर देखें, बिजली और वाई-फ़ाई भी देखें।",
            "पंपाचे उपकरण उत्तर देत नाही. स्वतः जाऊन पंप पाहा, वीज आणि वाय-फायही पाहा.",
        )
        pump.running -> {
            val left = (pump.maxRunMinutes - (now - (pump.startedAt ?: now)) / PumpRules.MINUTE).coerceAtLeast(1)
            tr(
                "Pump is ON. It stops by itself in $left min or sooner.",
                "पंप चालू है। $left मिनट में या उससे पहले अपने आप बंद होगा।",
                "पंप चालू आहे. $left मिनिटांत किंवा त्याआधी आपोआप बंद होईल.",
            )
        }
        pump.commandOn -> tr("Starting the pump…", "पंप चालू हो रहा है…", "पंप चालू होत आहे…")
        pump.hasPower == false -> tr("Pump is OFF. There is no power.", "पंप बंद है। बिजली नहीं है।", "पंप बंद आहे. वीज नाही.")
        else -> tr("Pump is OFF.", "पंप बंद है।", "पंप बंद आहे.")
    }
}

val AppStrings.pumpAuto get() = tr("Automatic", "ऑटोमैटिक", "ऑटोमॅटिक")
fun AppStrings.pumpAutoHint(stopAtPct: Float, maxMinutes: Int) = tr(
    "The pump starts only when today's advice says \"water now\". It stops at ${stopAtPct.roundToInt()}% soil water or after $maxMinutes min.",
    "पंप तभी चालू होगा जब आज की सलाह \"अभी पानी दें\" हो। मिट्टी में ${stopAtPct.roundToInt()}% पानी होने पर या $maxMinutes मिनट बाद बंद होगा।",
    "आजचा सल्ला \"आत्ता पाणी द्या\" असेल तरच पंप चालू होईल. जमिनीत ${stopAtPct.roundToInt()}% पाणी झाल्यावर किंवा $maxMinutes मिनिटांनी बंद होईल.",
)

/** AUTO is on, but the pump stays off. */
fun AppStrings.waitText(reason: WaitReason): String = when (reason) {
    WaitReason.DEVICE_SILENT -> tr("Waiting: the pump device does not answer.", "रुका है: पंप का उपकरण जवाब नहीं दे रहा।", "थांबले आहे: पंपाचे उपकरण उत्तर देत नाही.")
    WaitReason.NO_POWER -> tr("Waiting: there is no power.", "रुका है: बिजली नहीं है।", "थांबले आहे: वीज नाही.")
    WaitReason.STORM -> tr("Paused: thunderstorm expected.", "रुका है: आंधी-तूफ़ान की संभावना है।", "थांबले आहे: वादळाची शक्यता आहे.")
    WaitReason.RESTING -> tr("Resting, so the water can sink into the soil.", "थोड़ा रुका है, ताकि पानी मिट्टी में उतर जाए।", "थोडे थांबले आहे, म्हणजे पाणी जमिनीत मुरेल.")
    WaitReason.MOISTURE_NOT_MEASURED -> tr(
        "Waiting: no soil sensor reading. Automatic needs a working soil sensor.",
        "रुका है: मिट्टी के सेंसर का मान नहीं मिला। ऑटोमैटिक के लिए चालू सेंसर चाहिए।",
        "थांबले आहे: मातीच्या सेन्सरचे मूल्य नाही. ऑटोमॅटिकसाठी चालू सेन्सर हवा.",
    )
    WaitReason.RAIN_SOON -> tr("Not starting: rain is expected soon.", "चालू नहीं होगा: जल्द बारिश की संभावना है।", "चालू होणार नाही: लवकरच पावसाची शक्यता आहे.")
    WaitReason.NOT_NEEDED -> tr(
        "Not starting: today's advice does not say \"water now\".",
        "चालू नहीं होगा: आज की सलाह में \"अभी पानी दें\" नहीं है।",
        "चालू होणार नाही: आजच्या सल्ल्यात \"आत्ता पाणी द्या\" नाही.",
    )
}

val AppStrings.pumpConfirmTitle get() = tr("Start the pump?", "पंप चालू करें?", "पंप चालू करायचा?")
val AppStrings.pumpAutoConfirmTitle get() = tr("Let the pump start by itself?", "पंप को अपने आप चलने दें?", "पंप आपोआप चालू होऊ द्यायचा?")
val AppStrings.pumpSafetyLine get() = tr(
    "Make sure nobody is working at the pump, in the well or near wet wires.",
    "देख लें कि पंप पर, कुएँ में या गीले तारों के पास कोई काम नहीं कर रहा।",
    "पंपावर, विहिरीत किंवा ओल्या वायरजवळ कोणी काम करत नाही याची खात्री करा.",
)

/** What speaks against the farmer's own ON. They may still go on: it is their field. */
fun AppStrings.doubtText(reason: WaitReason): String = when (reason) {
    WaitReason.STORM -> tr(
        "Thunderstorm expected: stay away from the pump and the field.",
        "आंधी-तूफ़ान की संभावना है: पंप और खेत से दूर रहें।",
        "वादळाची शक्यता आहे: पंप आणि शेतापासून दूर राहा.",
    )
    WaitReason.RAIN_SOON -> tr(
        "Rain is expected soon. You may save this water.",
        "जल्द बारिश की संभावना है। यह पानी बच सकता है।",
        "लवकरच पावसाची शक्यता आहे. हे पाणी वाचू शकते.",
    )
    else -> tr("Today's advice does not ask for water.", "आज की सलाह में पानी देने को नहीं कहा गया है।", "आजच्या सल्ल्यात पाणी द्यायला सांगितलेले नाही.")
}

val AppStrings.pumpCommandFailed get() = tr(
    "The pump did not get the order. Try again, or use the starter by hand.",
    "पंप तक आदेश नहीं पहुँचा। फिर कोशिश करें, या स्टार्टर को हाथ से चलाएँ।",
    "पंपापर्यंत आदेश पोहोचला नाही. पुन्हा प्रयत्न करा, किंवा स्टार्टर हाताने वापरा.",
)
val AppStrings.pumpLongestRun get() = tr("Longest run", "ज़्यादा से ज़्यादा कितनी देर", "जास्तीत जास्त किती वेळ")
fun AppStrings.minutesText(minutes: Int) = tr("$minutes min", "$minutes मिनट", "$minutes मिनिटे")
val AppStrings.pumpStopAt get() = tr("Automatic stops when soil water is", "मिट्टी में इतना पानी होने पर ऑटोमैटिक बंद", "जमिनीत एवढे पाणी झाल्यावर ऑटोमॅटिक बंद")
val AppStrings.pumpHistory get() = tr("Past runs", "पंप कब-कब चला", "पंप कधी-कधी चालला")
val AppStrings.pumpNoRuns get() = tr("The pump has not run yet.", "पंप अभी तक नहीं चला।", "पंप अजून चाललेला नाही.")
val AppStrings.pumpOverWifi get() = tr(
    "Other pump device (over your own Wi-Fi)",
    "दूसरा पंप उपकरण (आपके अपने वाई-फ़ाई पर)",
    "दुसरे पंप उपकरण (तुमच्या स्वतःच्या वाय-फायवर)",
)

fun AppStrings.stopText(reason: StopReason): String = when (reason) {
    StopReason.FARMER -> tr("You switched it off", "आपने बंद किया", "तुम्ही बंद केला")
    StopReason.MAX_TIME -> tr("Longest run time was over", "तय समय पूरा हुआ", "ठरलेला वेळ संपला")
    StopReason.SOIL_WET_ENOUGH -> tr("Soil was wet enough", "मिट्टी में पानी पूरा हुआ", "जमिनीत पुरेसे पाणी झाले")
    StopReason.STORM -> tr("Thunderstorm", "आंधी-तूफ़ान", "वादळ")
    StopReason.NO_POWER -> tr("Power went off", "बिजली चली गई", "वीज गेली")
    StopReason.DEVICE_SILENT -> tr("Pump device stopped answering", "पंप के उपकरण ने जवाब देना बंद किया", "पंपाच्या उपकरणाने उत्तर देणे बंद केले")
    StopReason.DEVICE_STOPPED -> tr("The pump device stopped it", "पंप के उपकरण ने बंद किया", "पंपाच्या उपकरणाने बंद केला")
    StopReason.WAITED_TOO_LONG -> tr("Power did not come back for a day", "एक दिन तक बिजली नहीं आई", "एक दिवस वीज आली नाही")
}

/** "11 Dec, 4:20 pm · 45 min · Automatic". */
fun AppStrings.runText(run: PumpRun): String {
    val length = run.minutes?.let { if (it < 1f) tr("under 1 min", "1 मिनट से कम", "1 मिनिटापेक्षा कमी") else minutesText(it.roundToInt()) }
        ?: tr("running", "चल रहा है", "चालू आहे")
    val who = if (run.auto) pumpAuto else tr("By you", "आपने चलाया", "तुम्ही चालवला")
    return "${dateTimeText(run.startMillis)} · $length · $who"
}

/** "11 Dec, 4:20 pm" with the month in the farmer's language. */
fun AppStrings.dateTimeText(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("d MMM, h:mm a", locale))

val AppStrings.locale: Locale get() = Locale.forLanguageTag(tr("en", "hi", "mr") + "-IN")
