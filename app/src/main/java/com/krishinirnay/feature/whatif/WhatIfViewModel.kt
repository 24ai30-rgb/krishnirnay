package com.krishinirnay.feature.whatif

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.audit.AuditRepository
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.toDataSourceStatus
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.region.RegionCropRuleRegistry
import com.krishinirnay.core.decision.toRainOutlook
import com.krishinirnay.core.simulation.ScenarioAction
import com.krishinirnay.core.simulation.ScenarioBaseline
import com.krishinirnay.core.simulation.ScenarioInputs
import com.krishinirnay.core.simulation.ScenarioPolicy
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioSimulator
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Isolated scenario simulation. It only *reads* [FieldStateRepository] (the single source of truth) and never
 * writes to it or to any device: every run is a pure [ScenarioSimulator] call on a copied snapshot, and the only
 * thing persisted is a SIMULATION record in the Audit Trail.
 */
@HiltViewModel
class WhatIfViewModel @Inject constructor(
    private val fieldStateRepository: FieldStateRepository,
    private val profileRepository: ProfileRepository,
    private val weatherRepository: WeatherRepository,
    private val auditRepository: AuditRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WhatIfUiState())
    val uiState: StateFlow<WhatIfUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                fieldStateRepository.fieldState,
                fieldStateRepository.syncStatus,
                profileRepository.profile,
                weatherRepository.weather,
            ) { field, sync, profile, weather ->
                if (!AuditMapper.hasDecision(field) || field.sensors.usableMoisturePct == null) return@combine WhatIfBaseline.Unavailable
                val rain = weather.toRainOutlook()
                val ruleSet = RegionCropRuleRegistry.forRegionAndCrop(profile.farmLocation.state, profile.primaryCrop)
                val source = sync.toDataSourceStatus()
                WhatIfBaseline.Ready(
                    baseline = ScenarioBaseline(
                        sensors = field.sensors,
                        rainOutlook = rain,
                        cropStage = profile.seedlingStage.ifBlank { null },
                        diseaseResult = field.diseaseResult,
                        pestResult = field.pestResult,
                        deviceOnline = field.deviceStatus.isOnline,
                        baselineIsLive = sync.source == AppMode.LIVE && sync.isOnline,
                        ruleSet = ruleSet,
                    ),
                    actualDecision = field.decision,
                    dataSource = source,
                    lastUpdated = if (source == DataSourceStatus.MOCK) null else sync.lastSyncedAt ?: field.sensors.timestamp,
                    rainAvailable = rain != RainOutlook.UNKNOWN,
                )
            }.collect { baseline -> onBaseline(baseline) }
        }
    }

    private fun onBaseline(baseline: WhatIfBaseline) {
        _uiState.update { state ->
            when (baseline) {
                WhatIfBaseline.Unavailable -> state.copy(baseline = baseline, inputs = null, comparison = null)
                is WhatIfBaseline.Ready -> {
                    // An untouched scenario keeps following the real field; an edited one is left alone.
                    val follow = state.inputs == null || state.preset == ScenarioPreset.CURRENT
                    state.copy(
                        baseline = baseline,
                        inputs = if (follow) baseline.baseline.toInputs() else state.inputs,
                        postIrrigationMoisturePct = if (state.inputs == null) {
                            ScenarioPolicy.defaultPostIrrigationMoisture(baseline.baseline.ruleSet)
                        } else {
                            state.postIrrigationMoisturePct
                        },
                    )
                }
            }
        }
    }

    fun onPreset(preset: ScenarioPreset) {
        val ready = _uiState.value.baseline as? WhatIfBaseline.Ready ?: return
        if (preset == ScenarioPreset.CUSTOM) {
            _uiState.update { it.copy(preset = preset, notice = null) }
            return
        }
        val inputs = ScenarioPolicy.preset(preset, ready.baseline)
        _uiState.update {
            if (inputs == null) {
                it.copy(notice = "Rain forecast data is unavailable, so a rain scenario can't be based on real weather.")
            } else {
                it.copy(preset = preset, inputs = inputs, validationError = null, notice = null)
            }
        }
    }

    fun onEdit(transform: (ScenarioInputs) -> ScenarioInputs) {
        _uiState.update { state ->
            val current = state.inputs ?: return@update state
            state.copy(inputs = transform(current), preset = ScenarioPreset.CUSTOM, validationError = null, notice = null)
        }
    }

    fun onPostIrrigationMoisture(value: Float) {
        _uiState.update { it.copy(postIrrigationMoisturePct = value, validationError = null) }
    }

    fun reset() {
        val ready = _uiState.value.baseline as? WhatIfBaseline.Ready ?: return
        _uiState.update {
            it.copy(
                preset = ScenarioPreset.CURRENT,
                inputs = ready.baseline.toInputs(),
                postIrrigationMoisturePct = ScenarioPolicy.defaultPostIrrigationMoisture(ready.baseline.ruleSet),
                validationError = null,
                notice = null,
            )
        }
    }

    /** Evaluates both actions on the same baseline and records one SIMULATION audit event. Never touches real state. */
    fun runComparison() {
        val state = _uiState.value
        val ready = state.baseline as? WhatIfBaseline.Ready ?: return
        val inputs = state.inputs ?: return
        if (state.isRunning) return

        val wait = ScenarioSimulator.simulate(ready.baseline, inputs, ScenarioAction.WAIT)
        val irrigate = ScenarioSimulator.simulate(
            ready.baseline, inputs, ScenarioAction.IRRIGATE_NOW, state.postIrrigationMoisturePct,
        )
        if (wait == null || irrigate == null) {
            _uiState.update { it.copy(validationError = "Some values are outside the allowed range. Reset and try again.") }
            return
        }

        _uiState.update { it.copy(isRunning = true, validationError = null) }
        viewModelScope.launch {
            val baselineEventId = auditRepository.events.value.firstOrNull {
                !it.isSimulation && it.decision.recommendation == ready.actualDecision.recommendation.toString()
            }?.eventId
            val event = AuditMapper.simulation(
                eventId = UUID.randomUUID().toString(),
                now = Instant.now(),
                fieldId = fieldStateRepository.fieldState.value.fieldId,
                source = ready.dataSource,
                crop = profileRepository.profile.value.primaryCrop,
                baseline = ready.baseline,
                baselineDecision = ready.actualDecision,
                baselineEventId = baselineEventId,
                preset = state.preset,
                primary = wait,
                alternatives = listOf(irrigate),
                weather = weatherRepository.weather.value,
            )
            val saved = auditRepository.record(event).isSuccess
            _uiState.update {
                it.copy(
                    isRunning = false,
                    comparison = Comparison(
                        inputs = inputs,
                        postIrrigationMoisturePct = state.postIrrigationMoisturePct,
                        wait = wait,
                        irrigateNow = irrigate,
                        auditEventId = event.eventId.takeIf { saved },
                        saveFailed = !saved,
                    ),
                )
            }
        }
    }
}
