package com.krishinirnay.core.followup

import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult

/** "8 of your last 10 decisions worked". Only counts what the farmer said; it never changes a rule. */
object TrackRecord {
    const val LAST = 10

    /** Below this a share says nothing, so none is shown. */
    const val MIN_RESULTS = 3

    private val GOOD = setOf(FeedbackResult.CROP_IMPROVED, FeedbackResult.YIELD_IMPROVED, FeedbackResult.PEST_REDUCED, FeedbackResult.DISEASE_REDUCED)

    data class Score(val worked: Int, val of: Int)

    /** [entries]: newest first, one per decision, also the ones that do not count. */
    data class Record(val score: Score?, val entries: List<FeedbackEntry>)

    fun worked(entry: FeedbackEntry) = entry.actionTaken != FeedbackAction.NO && entry.result in GOOD

    /** Advice that was not followed, or has no result yet, can't have worked or failed. */
    fun counts(entry: FeedbackEntry) = entry.actionTaken != FeedbackAction.NO && entry.result != null

    fun of(all: List<FeedbackEntry>, demo: Boolean): Record {
        val entries = all.filter { it.demo == demo }
            .groupBy { it.decisionId ?: it.id } // entries from before decision ids existed stand alone
            .map { (_, same) -> same.filter { it.result != null }.maxByOrNull { it.timestamp } ?: same.maxBy { it.timestamp } }
            .sortedByDescending { it.timestamp }
        val counted = entries.filter(::counts).take(LAST)
        return Record(Score(counted.count(::worked), counted.size).takeIf { counted.size >= MIN_RESULTS }, entries)
    }
}
