package com.krishinirnay.core.followup

import com.krishinirnay.core.data.model.FeedbackEntry

/** Feedback as a table for field trials. English codes on purpose: the same file must mean the same to every reader. */
object FeedbackCsv {
    private const val HEADER = "time,crop,crop_stage,decision_id,recommendation,followed,result,demo,notes"

    fun of(entries: List<FeedbackEntry>): String = (listOf(HEADER) + entries.sortedBy { it.timestamp }.map { e ->
        listOf(e.timestamp, e.crop, e.cropStage, e.decisionId, e.recommendation, e.actionTaken, e.result, e.demo, e.notes).joinToString(",") { cell(it) }
    }).joinToString("\r\n", postfix = "\r\n")

    /** Quoted when needed; a leading = + - @ is defused so a spreadsheet never runs a farmer's note as a formula. */
    private fun cell(value: Any?): String {
        val text = value?.toString().orEmpty().let { if (it.firstOrNull() in setOf('=', '+', '-', '@')) "'$it" else it }
        return if (text.any { it in ",\"\r\n" }) "\"" + text.replace("\"", "\"\"") + "\"" else text
    }
}
