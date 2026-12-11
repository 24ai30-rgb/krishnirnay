package com.krishinirnay.followup

import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.followUpText
import com.krishinirnay.core.followup.FeedbackCsv
import com.krishinirnay.core.followup.FollowUp
import com.krishinirnay.core.followup.FollowUps
import com.krishinirnay.core.followup.FollowUps.DAY
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowUpsTest {
    private val start = 1_780_000_000_000L
    private val irrigate = FollowUp("d-1", "IrrigateWaterHigh", crop = "Soybean", madeAtMillis = start)

    private fun dueAfter(days: Double, answered: Set<String> = emptySet(), demo: Boolean = false) =
        FollowUps.due(listOf(irrigate), answered, start + (days * DAY).toLong(), demo)

    private fun remindAfter(days: Double, item: FollowUp = irrigate) =
        FollowUps.toRemind(listOf(item), emptySet(), start + (days * DAY).toLong(), demo = false)

    @Test
    fun `asked from day 3, dropped after day 10`() {
        assertTrue(dueAfter(2.9).isEmpty())
        assertEquals(listOf(irrigate), dueAfter(3.0))
        assertEquals(listOf(irrigate), dueAfter(10.0))
        assertTrue(dueAfter(10.1).isEmpty())
    }

    @Test
    fun `the notification comes on day 3 to 5, once`() {
        assertNull(remindAfter(2.0))
        assertEquals(irrigate, remindAfter(3.2))
        assertEquals(irrigate, remindAfter(5.5))
        assertNull(remindAfter(6.0))
        assertNull(remindAfter(3.2, irrigate.copy(reminded = true)))
    }

    @Test
    fun `an answered decision is never asked again, and demo stays in Mock Mode`() {
        assertTrue(dueAfter(4.0, answered = setOf("d-1")).isEmpty())
        assertTrue(dueAfter(4.0, demo = true).isEmpty())
    }

    @Test
    fun `the same advice every day is one question, and advice without a result is none`() {
        val one = FollowUps.add(emptyList(), irrigate)
        assertEquals(one, FollowUps.add(one, irrigate.copy(decisionId = "d-2", madeAtMillis = start + DAY)))
        assertEquals(one, FollowUps.add(one, FollowUp("d-3", "HealthyRange", madeAtMillis = start)))
        assertEquals(2, FollowUps.add(one, FollowUp("d-4", "SkipIrrigationRain", madeAtMillis = start)).size)
        // after ten days the old one makes room
        assertEquals(listOf("d-5"), FollowUps.add(one, irrigate.copy(decisionId = "d-5", madeAtMillis = start + 11 * DAY)).map { it.decisionId })
    }

    @Test
    fun `the question says what was advised and when`() =
        assertEquals("4 days ago the app said: Water the crop now.", EnglishStrings.followUpText(irrigate, start + 4 * DAY))

    @Test
    fun `csv has one row per answer and defuses formulas`() {
        val entry = FeedbackEntry(
            "1", Instant.EPOCH, "Soybean", null, "IrrigateWaterHigh", FeedbackAction.YES, FeedbackResult.CROP_IMPROVED,
            notes = "=HYPERLINK(\"x\"), ok", decisionId = "d-1",
        )
        val rows = FeedbackCsv.of(listOf(entry)).trim().split("\r\n")
        assertEquals("time,crop,crop_stage,decision_id,recommendation,followed,result,demo,notes", rows[0])
        assertEquals("1970-01-01T00:00:00Z,Soybean,,d-1,IrrigateWaterHigh,YES,CROP_IMPROVED,false,\"'=HYPERLINK(\"\"x\"\"), ok\"", rows[1])
    }
}
