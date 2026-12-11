package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.savings.Savings
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

val AppStrings.savingsTitle get() = tr("Water and money saved", "पानी और पैसे की बचत", "पाणी आणि पैशांची बचत")
val AppStrings.savingsNeedsSetup get() = tr(
    "Tell the app about your pump and how often you water. Then it can show what you save.",
    "ऐप को अपने पंप और पानी देने की आदत बताएँ। फिर वह दिखाएगा कि आपने कितना बचाया।",
    "अ‍ॅपला तुमच्या पंपाबद्दल आणि पाणी देण्याच्या सवयीबद्दल सांगा. मग तुम्ही किती वाचवले ते दिसेल.",
)
val AppStrings.savingsNone get() = tr(
    "Nothing saved yet this month. You save when the app says \"do not water\" and you skip it.",
    "इस महीने अभी बचत नहीं हुई। जब ऐप कहे \"पानी न दें\" और आप न दें, तब बचत होती है।",
    "या महिन्यात अजून बचत नाही. अ‍ॅप \"पाणी देऊ नका\" म्हणेल आणि तुम्ही दिले नाही, तेव्हा बचत होते.",
)
val AppStrings.savingsHow get() = tr(
    "Worked out from your usual watering habit and the days you did not need to water. It is not a meter reading.",
    "यह आपकी पानी देने की आदत और जिन दिनों पानी की ज़रूरत नहीं थी, उनसे निकाला गया है। यह मीटर का मान नहीं है।",
    "हे तुमच्या पाणी देण्याच्या सवयीवरून आणि ज्या दिवशी पाण्याची गरज नव्हती त्यावरून काढले आहे. हे मीटरचे मूल्य नाही.",
)
val AppStrings.savingsChartTitle get() = tr("Saved each month", "हर महीने की बचत", "दर महिन्याची बचत")

/** Rounded, because it is an estimate: 12,340 litres would look measured. */
fun roundedForFarmer(value: Float): Int = if (value >= 1_000) (value / 100).roundToInt() * 100 else value.roundToInt()

/** Digits grouped the Indian way: 1,20,000. */
fun indianNumber(value: Int): String = value.toString().replace(Regex("(\\d)(?=(\\d\\d)+\\d$)"), "$1,")

fun AppStrings.litresText(litres: Float) = indianNumber(roundedForFarmer(litres)).let { tr("$it litres of water", "$it लीटर पानी", "$it लिटर पाणी") }
fun AppStrings.rupeesText(rupees: Float) = "₹" + indianNumber(rupees.roundToInt())

/** "24,000 litres of water and ₹120"; only what can be worked out from what the farmer filled in. Null = nothing saved. */
fun AppStrings.savedText(saved: Savings): String? {
    if (saved.hours < 0.05f) return null
    val parts = listOfNotNull(saved.litres?.let(::litresText), saved.rupees?.let(::rupeesText)).ifEmpty {
        val hours = "%.1f".format(Locale.US, saved.hours)
        listOf(tr("$hours hours of pumping", "$hours घंटे पंप चलाना", "$hours तास पंप चालवणे"))
    }
    return parts.joinToString(tr(" and ", " और ", " आणि "))
}

fun AppStrings.savedThisMonth(saved: Savings): String =
    savedText(saved)?.let { tr("This month you saved $it.", "इस महीने आपने $it बचाया।", "या महिन्यात तुम्ही $it वाचवले.") } ?: savingsNone

fun AppStrings.monthName(month: YearMonth, style: TextStyle = TextStyle.SHORT): String = month.month.getDisplayName(style, locale)
