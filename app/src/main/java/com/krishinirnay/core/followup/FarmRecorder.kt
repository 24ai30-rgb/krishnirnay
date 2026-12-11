package com.krishinirnay.core.followup

import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.savings.SavingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** Watches today's decision and notes down what is needed later. It only observes: nothing here changes a decision. */
@Singleton
class FarmRecorder @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val fieldStateRepository: FieldStateRepository,
    private val profileRepository: ProfileRepository,
    private val followUps: FollowUpRepository,
    private val savings: SavingsRepository,
) {
    fun start() {
        scope.launch {
            fieldStateRepository.fieldState
                .filter { it.decision.decisionId.isNotBlank() }
                .distinctUntilChangedBy { it.decision.decisionId to it.dataSource }
                .collect { onDecision(it) }
        }
    }

    private suspend fun onDecision(state: FieldState) {
        val profile = profileRepository.profile.value
        savings.noteAdvice(state.decision.irrigationAction, demo = state.dataSource == AppMode.MOCK)
        followUps.add(
            FollowUp(
                decisionId = state.decision.decisionId,
                recommendation = state.decision.recommendation.toString(),
                crop = profile.primaryCrop,
                stage = profile.seedlingStage.ifBlank { null },
                madeAtMillis = state.sensors.timestamp.toEpochMilli(),
                demo = state.dataSource == AppMode.MOCK,
            ),
        )
    }
}
