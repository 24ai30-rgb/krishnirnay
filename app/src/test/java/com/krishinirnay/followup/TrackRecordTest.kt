package com.krishinirnay.followup

import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.followup.TrackRecord
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackRecordTest {
    private var clock = 0L
    private fun entry(
        result: FeedbackResult?, action: FeedbackAction = FeedbackAction.YES, decision: String? = null, demo: Boolean = false,
    ) = FeedbackEntry("f${clock}", Instant.ofEpochSecond(clock++), "Cotton", null, "PlanIrrigationSoon", action, result, decisionId = decision, demo = demo)

    @Test
    fun `worked means a good result after the farmer followed the advice, fully or partly`() {
        val good = setOf(FeedbackResult.CROP_IMPROVED, FeedbackResult.YIELD_IMPROVED, FeedbackResult.PEST_REDUCED, FeedbackResult.DISEASE_REDUCED)
        FeedbackResult.entries.forEach { result ->
            assertEquals(result.name, result in good, TrackRecord.worked(entry(result)))
            assertEquals(result.name, result in good, TrackRecord.worked(entry(result, FeedbackAction.PARTIALLY)))
            assertFalse(result.name, TrackRecord.worked(entry(result, FeedbackAction.NO)))
        }
        assertFalse(TrackRecord.worked(entry(null)))
    }

    @Test
    fun `no number below three results`() {
        val two = listOf(entry(FeedbackResult.CROP_IMPROVED), entry(FeedbackResult.CROP_IMPROVED), entry(null), entry(null, FeedbackAction.NO))
        assertNull(TrackRecord.of(two, demo = false).score)
        assertEquals(TrackRecord.Score(2, 3), TrackRecord.of(two + entry(FeedbackResult.NO_CHANGE), demo = false).score)
    }

    @Test
    fun `only the last ten followed decisions count, newest first in the list`() {
        val old = List(5) { entry(FeedbackResult.CROP_WORSE) }
        val recent = List(8) { entry(FeedbackResult.CROP_IMPROVED) } + List(2) { entry(FeedbackResult.NO_CHANGE) }
        val record = TrackRecord.of(old + recent, demo = false)
        assertEquals(TrackRecord.Score(8, 10), record.score)
        assertEquals(15, record.entries.size)
        assertEquals(FeedbackResult.NO_CHANGE, record.entries.first().result)
    }

    @Test
    fun `two answers about one decision count once, the later one`() {
        val entries = listOf(
            entry(FeedbackResult.CROP_IMPROVED, decision = "a"), entry(FeedbackResult.CROP_IMPROVED, decision = "b"),
            entry(FeedbackResult.CROP_IMPROVED, decision = "c"), entry(FeedbackResult.CROP_WORSE, decision = "a"),
        )
        assertEquals(TrackRecord.Score(2, 3), TrackRecord.of(entries, demo = false).score)
    }

    @Test
    fun `an early answer without a result does not erase an earlier result`() {
        val entries = List(3) { entry(FeedbackResult.CROP_IMPROVED, decision = "d$it") } + entry(null, decision = "d0")
        assertEquals(TrackRecord.Score(3, 3), TrackRecord.of(entries, demo = false).score)
    }

    @Test
    fun `demo and real feedback never mix, and entries from before ids existed still count`() {
        val entries = List(3) { entry(FeedbackResult.CROP_IMPROVED) } + List(4) { entry(FeedbackResult.NO_CHANGE, demo = true) }
        assertEquals(TrackRecord.Score(3, 3), TrackRecord.of(entries, demo = false).score)
        assertEquals(TrackRecord.Score(0, 4), TrackRecord.of(entries, demo = true).score)
        assertTrue(TrackRecord.of(emptyList(), demo = false).entries.isEmpty())
    }
}
