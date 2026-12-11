package com.krishinirnay.core.followup

import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.decision.RecommendationOutcome
import kotlinx.serialization.Serializable

/** A decision the app will ask about in a few days: "Did it work?" */
@Serializable
data class FollowUp(
    val decisionId: String,
    /** [RecommendationOutcome] name, as in [FeedbackEntry.recommendation]. */
    val recommendation: String,
    val crop: String? = null,
    val stage: String? = null,
    val madeAtMillis: Long,
    /** Made in Mock Mode: asked only there, and never counted with the real ones. */
    val demo: Boolean = false,
    /** The reminder was shown once; the Dashboard keeps asking until [FollowUps.DROP_AFTER_DAYS]. */
    val reminded: Boolean = false,
)

/** The three one-tap answers. "Worse" and the other results stay on the Dashboard's longer form. */
enum class FollowUpAnswer(val action: FeedbackAction, val result: FeedbackResult?) {
    WORKED(FeedbackAction.YES, FeedbackResult.CROP_IMPROVED),
    NO_CHANGE(FeedbackAction.YES, FeedbackResult.NO_CHANGE),
    NOT_DONE(FeedbackAction.NO, null),
}

/** Which decisions to ask about, and when. Pure: the clock comes in as a parameter. */
object FollowUps {
    const val ASK_AFTER_DAYS = 3
    const val REMIND_UNTIL_DAYS = 5
    const val DROP_AFTER_DAYS = 10
    const val DAY = 24 * 3_600_000L

    /** Only advice that can turn out right or wrong. "Watch the heat" or "all fine" has no result to ask for. */
    private val ASKED = setOf(
        RecommendationOutcome.IrrigateSevere, RecommendationOutcome.IrrigateWaterHigh, RecommendationOutcome.ShadeOrIrrigateHeat,
        RecommendationOutcome.PlanIrrigationSoon, RecommendationOutcome.SkipIrrigationRain, RecommendationOutcome.NoIrrigationNeeded,
        RecommendationOutcome.ReviewCropHealthHigh, RecommendationOutcome.ReviewCropHealthModerate, RecommendationOutcome.TreatPestDetected,
    ).map { it.toString() }.toSet()

    /** [waiting] with [new] added, unless there is nothing to ask or the same advice is already waiting. Old ones drop out. */
    fun add(waiting: List<FollowUp>, new: FollowUp): List<FollowUp> {
        val fresh = waiting.filter { new.madeAtMillis - it.madeAtMillis <= DROP_AFTER_DAYS * DAY }
        val known = fresh.any { it.demo == new.demo && (it.decisionId == new.decisionId || it.recommendation == new.recommendation) }
        return if (new.recommendation !in ASKED || known) fresh else fresh + new
    }

    /** What to ask now, oldest first. [answered]: decisionIds that already have feedback. */
    fun due(waiting: List<FollowUp>, answered: Set<String>, nowMillis: Long, demo: Boolean): List<FollowUp> = waiting
        .filter { it.demo == demo && it.decisionId !in answered && nowMillis - it.madeAtMillis in ASK_AFTER_DAYS * DAY..DROP_AFTER_DAYS * DAY }
        .sortedBy { it.madeAtMillis }

    /** The one decision today's reminder is about: 3 to 5 days old and not reminded yet. */
    fun toRemind(waiting: List<FollowUp>, answered: Set<String>, nowMillis: Long, demo: Boolean): FollowUp? =
        due(waiting, answered, nowMillis, demo).firstOrNull { !it.reminded && nowMillis - it.madeAtMillis < (REMIND_UNTIL_DAYS + 1) * DAY }
}
