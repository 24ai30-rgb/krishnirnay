package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.data.model.Alert
import com.krishinirnay.core.data.model.AlertKind
import com.krishinirnay.core.data.model.RiskLevel
import kotlin.math.roundToInt

fun AppStrings.titleFor(alert: Alert): String = when (val kind = alert.kind) {
    is AlertKind.RiskUp -> if (alert.riskLevel == RiskLevel.HIGH) {
        tr("Your field is at high risk", "आपके खेत को ज़्यादा खतरा है", "तुमच्या शेताला जास्त धोका आहे")
    } else {
        tr("Your field needs attention", "आपके खेत पर ध्यान दें", "तुमच्या शेताकडे लक्ष द्या")
    }
    is AlertKind.Disease -> diseaseName(kind.name)
    is AlertKind.Pest -> kind.name?.let { pestName(it) } ?: tr("Pest on your crop", "फसल पर कीट", "पिकावर कीड")
}

fun AppStrings.messageFor(alert: Alert): String = when (val kind = alert.kind) {
    is AlertKind.RiskUp -> textFor(kind.recommendation)
    is AlertKind.Disease -> sureText((kind.confidence * 100).roundToInt()) + ". " + confirmBeforeSpraying
    is AlertKind.Pest -> sureText((kind.confidence * 100).roundToInt()) + ". " + confirmBeforeSpraying
}
