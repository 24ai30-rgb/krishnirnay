package com.krishinirnay.core.followup

import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.repository.FeedbackRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Decisions waiting for "Did it work?", and the one place a one-tap answer becomes feedback. */
@Singleton
class FollowUpRepository @Inject constructor(
    private val farm: FarmStores,
    private val feedback: FeedbackRepository,
    private val settings: SettingsRepository,
) {
    private val demo get() = settings.appMode.value == AppMode.MOCK

    val due: Flow<List<FollowUp>> = combine(farm.followUps.flow, feedback.entries, settings.appMode) { waiting, entries, mode ->
        FollowUps.due(waiting, entries.ids(), System.currentTimeMillis(), mode == AppMode.MOCK)
    }

    suspend fun add(new: FollowUp) {
        if (new.decisionId in feedback.load().ids()) return
        val waiting = farm.followUps.read()
        if (FollowUps.add(waiting, new) != waiting) farm.followUps.update { FollowUps.add(it, new) }
    }

    suspend fun nextReminder(): FollowUp? =
        FollowUps.toRemind(farm.followUps.read(), feedback.load().ids(), System.currentTimeMillis(), demo)

    suspend fun markReminded(decisionId: String) =
        farm.followUps.update { list -> list.map { if (it.decisionId == decisionId) it.copy(reminded = true) else it } }

    suspend fun answer(decisionId: String, answer: FollowUpAnswer) {
        val asked = farm.followUps.read().firstOrNull { it.decisionId == decisionId } ?: return
        feedback.record(
            FeedbackEntry(
                id = UUID.randomUUID().toString(), timestamp = Instant.now(), crop = asked.crop, cropStage = asked.stage,
                recommendation = asked.recommendation, actionTaken = answer.action, result = answer.result,
                decisionId = asked.decisionId, demo = asked.demo,
            ),
        )
        farm.followUps.update { list -> list.filterNot { it.decisionId == decisionId } }
    }

    /** Mock Mode: three days pass at once, so the question can be shown in a demo. */
    suspend fun threeDaysLater() {
        if (demo) farm.followUps.update { list -> list.map { if (it.demo) it.copy(madeAtMillis = it.madeAtMillis - FollowUps.ASK_AFTER_DAYS * FollowUps.DAY) else it } }
    }

    private fun List<FeedbackEntry>.ids() = mapNotNull { it.decisionId }.toSet()
}
