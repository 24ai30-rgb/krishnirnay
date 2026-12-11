package com.krishinirnay.core.designsystem.strings

import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The one-line way to add text: all three languages side by side, so none can be forgotten.
 * Older text lives as fields in [AppStrings]; new text is an extension in this package that calls [tr].
 */
fun AppStrings.tr(en: String, hi: String, mr: String): String = when {
    this === HindiStrings -> hi
    this === MarathiStrings -> mr
    else -> en
}

val AppStrings.back get() = tr("Back", "वापस", "मागे")

/** The forecast's "Mon" as the farmer's own word for the day. Anything else stays as it is. */
fun AppStrings.dayName(short: String): String {
    val day = DayOfWeek.entries.firstOrNull { it.name.startsWith(short.uppercase()) && short.length >= 3 } ?: return short
    return day.getDisplayName(TextStyle.FULL, Locale.forLanguageTag(tr("en", "hi", "mr")))
}
