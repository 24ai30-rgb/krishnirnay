package com.krishinirnay.core.explain

import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.decision.ReasonOutcome
import com.krishinirnay.core.decision.ReasonOutcome.EstimatedMoisture
import com.krishinirnay.core.decision.ReasonOutcome.SensorNotTrusted
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.designsystem.strings.pestName
import com.krishinirnay.core.designsystem.strings.sensorProblemText
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.designsystem.strings.tr
import kotlin.math.roundToInt

/**
 * Turns a decision into 2 to 4 short sentences: what to do, why, and what to keep in mind. Pure Kotlin, so every
 * decision can be shown and spoken in airplane mode without any AI model. A language model may rephrase this text
 * elsewhere; it never writes it and never changes the decision.
 */
object DecisionExplainer {
    const val MAX_SENTENCES = 4

    fun explain(decision: DecisionOutput, s: AppStrings): List<String> {
        val whatToDo = s.sayWhatToDo(decision.recommendation)
        val why = decision.reasons
            .sortedByDescending(::weight)
            .mapNotNull { s.sayWhy(it) }
            .take(2)
        val keepInMind = s.sayKeepInMind(decision) ?: s.textFor(decision.expectedBenefit)
        return (listOf(whatToDo) + why + keepInMind).take(MAX_SENTENCES)
    }

    fun explainText(decision: DecisionOutput, s: AppStrings): String = explain(decision, s).joinToString(" ")

    /** A storm is said first, then what caused the advice, then the things that are fine. */
    private fun weight(reason: ReasonOutcome): Int = when (reason) {
        ReasonOutcome.StormExpected -> 10
        is ReasonOutcome.SoilMoisture -> rank(reason.risk) * 2 + 1
        is EstimatedMoisture -> rank(reason.risk) * 2 + 1
        ReasonOutcome.MoistureNotKnown -> 5
        is ReasonOutcome.Temperature -> rank(reason.risk) * 2
        is ReasonOutcome.CropHealthAssessed -> rank(reason.risk) * 2
        is ReasonOutcome.PestAssessed -> rank(reason.risk) * 2
        ReasonOutcome.RainExpectedSoon -> 4
        else -> -1
    }

    private fun rank(risk: RiskLevel) = when (risk) {
        RiskLevel.HIGH -> 3
        RiskLevel.MEDIUM -> 2
        RiskLevel.LOW -> 1
        RiskLevel.UNKNOWN -> 0
    }
}

/** The decision in one short, speakable sentence. */
fun AppStrings.sayWhatToDo(outcome: RecommendationOutcome): String = when (outcome) {
    RecommendationOutcome.IrrigateSevere -> tr(
        "Water the crop now. The soil is very dry and the day is very hot.",
        "अभी पानी दें। मिट्टी बहुत सूखी है और गर्मी बहुत तेज़ है।",
        "आत्ताच पाणी द्या. जमीन खूप कोरडी आहे आणि उष्णता खूप जास्त आहे.",
    )
    RecommendationOutcome.IrrigateWaterHigh -> tr("Water the crop now.", "अभी फसल को पानी दें।", "आत्ताच पिकाला पाणी द्या.")
    RecommendationOutcome.ShadeOrIrrigateHeat -> tr(
        "Protect the crop from heat today: give shade or a light watering in the evening.",
        "आज फसल को गर्मी से बचाएँ: छाया दें या शाम को हल्का पानी दें।",
        "आज पिकाला उष्णतेपासून वाचवा: सावली द्या किंवा संध्याकाळी हलके पाणी द्या.",
    )
    RecommendationOutcome.ReviewCropHealthHigh -> tr(
        "Treat the crop disease soon. Ask an expert which medicine is right.",
        "फसल के रोग का इलाज जल्दी करें। कौन सी दवा सही है, विशेषज्ञ से पूछें।",
        "पिकावरील रोगाचा उपचार लवकर करा. कोणते औषध योग्य आहे ते तज्ज्ञांना विचारा.",
    )
    RecommendationOutcome.TreatPestDetected -> tr(
        "Act against the pest soon. Look at the plants and ask an expert which medicine is right.",
        "कीट पर जल्दी कार्रवाई करें। पौधे देखें और सही दवा विशेषज्ञ से पूछें।",
        "किडीवर लवकर उपाय करा. झाडे पाहा आणि योग्य औषध तज्ज्ञांना विचारा.",
    )
    RecommendationOutcome.PlanIrrigationSoon -> tr(
        "Water the crop by tomorrow.", "कल तक फसल को पानी दें।", "उद्यापर्यंत पिकाला पाणी द्या.",
    )
    RecommendationOutcome.SkipIrrigationRain -> tr(
        "Do not water today. Wait for the rain.", "आज पानी न दें। बारिश का इंतज़ार करें।", "आज पाणी देऊ नका. पावसाची वाट पाहा.",
    )
    RecommendationOutcome.NoIrrigationNeeded -> tr(
        "No watering needed today.", "आज पानी देने की ज़रूरत नहीं।", "आज पाणी देण्याची गरज नाही.",
    )
    RecommendationOutcome.MonitorTemperature -> tr(
        "Watch the heat today.", "आज गर्मी पर नज़र रखें।", "आज उष्णतेवर लक्ष ठेवा.",
    )
    RecommendationOutcome.MonitorPestRisk -> tr(
        "Check the plants for pests every day.", "हर दिन पौधों पर कीट देखें।", "दररोज झाडांवर कीड आहे का पाहा.",
    )
    RecommendationOutcome.ReviewCropHealthModerate -> tr(
        "Check the leaves every day. A disease may be starting.",
        "हर दिन पत्ते देखें। रोग शुरू हो सकता है।",
        "दररोज पाने तपासा. रोगाची सुरुवात असू शकते.",
    )
    RecommendationOutcome.HealthyRange -> tr(
        "Your field is fine today. Nothing to do.", "आज आपका खेत ठीक है। कुछ करने की ज़रूरत नहीं।", "आज तुमचे शेत ठीक आहे. काही करण्याची गरज नाही.",
    )
    RecommendationOutcome.NotEnoughData -> tr(
        "The app does not know enough to advise you today.",
        "आज सलाह देने के लिए ऐप के पास पूरी जानकारी नहीं है।",
        "आज सल्ला देण्यासाठी अ‍ॅपकडे पुरेशी माहिती नाही.",
    )
}

private fun AppStrings.sayWhy(reason: ReasonOutcome): String? = when (reason) {
    is ReasonOutcome.SoilMoisture -> sayMoisture(reason.pct.roundToInt(), reason.risk)
    is EstimatedMoisture -> sayMoisture(reason.pct.roundToInt(), reason.risk)
    ReasonOutcome.MoistureNotKnown -> tr(
        "Feel the soil with your hand: if it is dry one finger deep, the crop may need water.",
        "हाथ से मिट्टी देखें: एक उंगली गहराई तक सूखी हो तो फसल को पानी की ज़रूरत हो सकती है।",
        "हाताने माती तपासा: एक बोट खोलीपर्यंत कोरडी असेल तर पिकाला पाण्याची गरज असू शकते.",
    )
    is ReasonOutcome.Temperature -> {
        val c = reason.celsius.roundToInt()
        when (reason.risk) {
            RiskLevel.HIGH -> tr("It is very hot: $c °C.", "बहुत गर्मी है: $c °C।", "खूप उष्णता आहे: $c °C.")
            RiskLevel.MEDIUM -> tr("It is hot: $c °C.", "गर्मी है: $c °C।", "उष्णता आहे: $c °C.")
            else -> tr("The temperature is fine: $c °C.", "तापमान ठीक है: $c °C।", "तापमान ठीक आहे: $c °C.")
        }
    }
    is ReasonOutcome.CropHealthAssessed -> reason.diseaseName?.let { diseaseName(it) }?.let { name ->
        if (reason.risk == RiskLevel.LOW) {
            tr("The last leaf photo looks fine: $name.", "पिछली पत्ती की फोटो ठीक है: $name।", "मागील पानाचा फोटो ठीक आहे: $name.")
        } else {
            tr("The last leaf photo shows: $name.", "पिछली पत्ती की फोटो में दिखा: $name।", "मागील पानाच्या फोटोत दिसले: $name.")
        }
    }
    is ReasonOutcome.PestAssessed -> reason.pestName?.let { pestName(it) }?.let {
        tr("The last pest photo shows: $it.", "पिछली कीट फोटो में दिखा: $it।", "मागील कीड फोटोत दिसले: $it.")
    }
    ReasonOutcome.RainExpectedSoon -> tr("Rain is likely soon.", "जल्द बारिश हो सकती है।", "लवकरच पाऊस येऊ शकतो.")
    ReasonOutcome.StormExpected -> tr(
        "A thunderstorm is likely: stay out of the field.",
        "आंधी और बिजली का खतरा है: खेत से दूर रहें।",
        "वादळ आणि विजांचा धोका आहे: शेतात जाऊ नका.",
    )
    else -> null
}

private fun AppStrings.sayMoisture(pct: Int, risk: RiskLevel): String = when (risk) {
    RiskLevel.HIGH -> tr("The soil is very dry: $pct% water.", "मिट्टी बहुत सूखी है: $pct% पानी।", "जमीन खूप कोरडी आहे: $pct% पाणी.")
    RiskLevel.MEDIUM -> tr("The soil is getting dry: $pct% water.", "मिट्टी सूख रही है: $pct% पानी।", "जमीन कोरडी होत आहे: $pct% पाणी.")
    else -> tr("The soil has enough water: $pct%.", "मिट्टी में पर्याप्त पानी है: $pct%।", "जमिनीत पुरेसे पाणी आहे: $pct%.")
}

private fun AppStrings.sayKeepInMind(decision: DecisionOutput): String? {
    val problem = decision.reasons.filterIsInstance<SensorNotTrusted>().firstOrNull()
    val estimated = decision.reasons.any { it is EstimatedMoisture }
    return when {
        problem != null -> sensorProblemText(problem.problem) + tr(".", "।", ".")
        estimated -> tr(
            "This is an estimate from weather, soil and crop, not a measurement.",
            "यह मौसम, मिट्टी और फसल से लगाया अनुमान है, माप नहीं।",
            "हा हवामान, माती आणि पिकावरून काढलेला अंदाज आहे, मोजमाप नाही.",
        )
        decision.reasons.any { it == ReasonOutcome.DeviceOffline } -> tr(
            "The field device is offline, so this uses the last reading.",
            "खेत का उपकरण बंद है, इसलिए यह पिछली रीडिंग से है।",
            "शेतातील उपकरण बंद आहे, म्हणून हे मागील नोंदीवरून आहे.",
        )
        else -> null
    }
}
