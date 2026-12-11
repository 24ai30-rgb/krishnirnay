package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.data.model.MandiPrice
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.market.PriceSpan
import com.krishinirnay.core.market.PriceTrends
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

val AppStrings.nearestMandisTitle get() = tr("Nearest mandis", "सबसे पास की मंडियाँ", "जवळच्या बाजार समित्या")

fun AppStrings.kmAway(km: Int) = if (km < 5) {
    tr("in your district", "आपके ज़िले में", "तुमच्या जिल्ह्यात")
} else {
    tr("about $km km", "लगभग $km किमी", "सुमारे $km किमी")
}

fun AppStrings.priceChangeText(pct: Int, span: PriceSpan, market: String): String {
    val n = abs(pct)
    val week = span == PriceSpan.WEEK
    return when {
        pct == 0 && week -> tr("Price about the same this week at $market", "$market में इस हफ़्ते भाव लगभग वही है", "$market येथे या आठवड्यात भाव जवळपास तेवढाच आहे")
        pct == 0 -> tr("Price about the same this month at $market", "$market में इस महीने भाव लगभग वही है", "$market येथे या महिन्यात भाव जवळपास तेवढाच आहे")
        pct > 0 && week -> tr("Price up $n% this week at $market", "$market में इस हफ़्ते भाव $n% बढ़ा", "$market येथे या आठवड्यात भाव $n% वाढला")
        pct > 0 -> tr("Price up $n% this month at $market", "$market में इस महीने भाव $n% बढ़ा", "$market येथे या महिन्यात भाव $n% वाढला")
        week -> tr("Price down $n% this week at $market", "$market में इस हफ़्ते भाव $n% घटा", "$market येथे या आठवड्यात भाव $n% घसरला")
        else -> tr("Price down $n% this month at $market", "$market में इस महीने भाव $n% घटा", "$market येथे या महिन्यात भाव $n% घसरला")
    }
}

val AppStrings.priceHistoryShort get() = tr(
    "The weekly change shows after 7 days of prices.",
    "7 दिन के भाव जमा होने पर हफ़्ते का बदलाव दिखेगा।",
    "7 दिवसांचे भाव जमा झाल्यावर आठवड्याचा बदल दिसेल.",
)

val AppStrings.priceCaveat get() = tr(
    "These are reported prices, not a promise. Your price depends on quality and the day. Call the mandi before you go.",
    "ये बताए गए भाव हैं, पक्का वादा नहीं। आपका भाव माल और दिन पर निर्भर है। जाने से पहले मंडी को फ़ोन करें।",
    "हे नोंदवलेले भाव आहेत, खात्री नाही. तुमचा भाव मालाच्या प्रतीवर आणि दिवसावर अवलंबून आहे. जाण्यापूर्वी बाजार समितीला फोन करा.",
)

/** "Akola pays ₹100 more per quintal, but it is about 220 km. Count the transport." Null with fewer than two mandis. */
fun AppStrings.mandiCompareText(nearest: List<MandiPrice>): String? {
    val home = nearest.firstOrNull() ?: return null
    if (nearest.size < 2) return null
    val best = nearest.maxBy { it.modalPricePerQuintal ?: 0f }
    val more = ((best.modalPricePerQuintal ?: 0f) - (home.modalPricePerQuintal ?: 0f)).roundToInt()
    if (more <= 0) {
        return tr("${home.market} has the best price of these mandis.", "इन मंडियों में ${home.market} का भाव सबसे अच्छा है।", "या बाजार समित्यांमध्ये ${home.market} चा भाव सर्वात चांगला आहे.")
    }
    val km = best.distanceKm?.takeIf { it >= 5 }
    return if (km == null) {
        tr(
            "${best.market} pays ₹$more more per quintal than ${home.market}.",
            "${best.market} में ${home.market} से ₹$more प्रति क्विंटल ज़्यादा भाव है।",
            "${best.market} येथे ${home.market} पेक्षा ₹$more प्रति क्विंटल जास्त भाव आहे.",
        )
    } else {
        tr(
            "${best.market} pays ₹$more more per quintal than ${home.market}, but it is about $km km away. Count the transport cost.",
            "${best.market} में ${home.market} से ₹$more प्रति क्विंटल ज़्यादा भाव है, पर वह लगभग $km किमी दूर है। गाड़ी का खर्च भी जोड़ें।",
            "${best.market} येथे ${home.market} पेक्षा ₹$more प्रति क्विंटल जास्त भाव आहे, पण ते सुमारे $km किमी दूर आहे. वाहतुकीचा खर्चही धरा.",
        )
    }
}

/** Everything the app can honestly say about prices, in the order it is shown and spoken. */
fun AppStrings.marketSummary(market: MarketState, today: LocalDate = LocalDate.now()): List<String> {
    val nearest = PriceTrends.nearest(market.markets)
    val home = nearest.firstOrNull()
    val changes = home?.let { mandi ->
        PriceSpan.entries.mapNotNull { span ->
            PriceTrends.changePct(market.history, mandi.market, mandi.variety, span, today)
                ?.let { priceChangeText(it, span, mandi.market) + tr(".", "।", ".") }
        }
    }.orEmpty()
    return (changes.ifEmpty { listOf(priceHistoryShort) } + listOfNotNull(mandiCompareText(nearest)))
}
