package com.krishinirnay.core.designsystem.strings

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
