package com.krishinirnay.core.audit

import android.util.Log
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.toRainOutlook
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Watches the one shared [FieldStateRepository] and writes an [AuditEvent] whenever the Decision Engine's
 * outcome meaningfully changes (a different recommendation/risk/data source/scan) — not on every sensor tick.
 * It only observes: it never feeds anything back into the engine or the repositories.
 */
@Singleton
class DecisionAuditRecorder @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val fieldStateRepository: FieldStateRepository,
    private val profileRepository: ProfileRepository,
    private val weatherRepository: WeatherRepository,
    private val auditRepository: AuditRepository,
) {
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch {
            auditRepository.isLoaded.first { it }
            var lastKey = auditRepository.events.value.firstOrNull { !it.isSimulation }?.decisionKey()
            fieldStateRepository.fieldState.collect { state ->
                if (!AuditMapper.hasDecision(state)) return@collect
                val profile = profileRepository.profile.value
                val weather = weatherRepository.weather.value
                val event = AuditMapper.fieldDecision(
                    eventId = UUID.randomUUID().toString(),
                    now = Instant.now(),
                    state = state,
                    sync = fieldStateRepository.syncStatus.value,
                    crop = profile.primaryCrop,
                    cropStage = profile.seedlingStage.ifBlank { null },
                    weather = weather,
                    rainOutlook = weather.toRainOutlook(),
                )
                val key = event.decisionKey()
                if (key == lastKey) return@collect
                auditRepository.record(event)
                    .onSuccess { lastKey = key }
                    .onFailure { Log.w(TAG, "could not save audit event: ${it.javaClass.simpleName}") }
            }
        }
    }

    private companion object {
        const val TAG = "DecisionAuditRecorder"
    }
}

/** Two field-decision events with equal keys describe the same outcome, so the second is not recorded. */
internal fun AuditEvent.decisionKey(): List<Any?> = listOf(
    decision.overallRisk, decision.waterStressRisk, decision.heatRisk, decision.cropHealthRisk, decision.pestRisk,
    decision.recommendation, dataSource, inputs.deviceOnline, inputs.rainOutlook,
    modelOutputs.disease?.scannedAtMillis, modelOutputs.pest?.scannedAtMillis,
)
