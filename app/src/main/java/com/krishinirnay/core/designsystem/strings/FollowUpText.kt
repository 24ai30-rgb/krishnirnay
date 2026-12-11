package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.explain.sayWhatToDo
import com.krishinirnay.core.followup.FollowUp
import com.krishinirnay.core.followup.FollowUpAnswer

val AppStrings.didItWork get() = tr("Did it work?", "क्या इससे फायदा हुआ?", "याचा फायदा झाला का?")

/** "3 days ago the app said: Water the crop now." */
fun AppStrings.followUpText(item: FollowUp, nowMillis: Long = System.currentTimeMillis()): String {
    val days = ((nowMillis - item.madeAtMillis) / (24 * 3_600_000L)).toInt()
    val advice = sayWhatToDo(AuditMapper.recommendationOf(item.recommendation))
    return tr("$days days ago the app said: $advice", "$days दिन पहले ऐप ने कहा था: $advice", "$days दिवसांपूर्वी अ‍ॅपने सांगितले होते: $advice")
}

fun AppStrings.answerText(answer: FollowUpAnswer): String = when (answer) {
    FollowUpAnswer.WORKED -> tr("Yes, it worked", "हाँ, फायदा हुआ", "हो, फायदा झाला")
    FollowUpAnswer.NO_CHANGE -> tr("I did it, no change", "किया, पर फर्क नहीं", "केले, पण फरक नाही")
    FollowUpAnswer.NOT_DONE -> tr("I did not do it", "मैंने नहीं किया", "मी केले नाही")
}
