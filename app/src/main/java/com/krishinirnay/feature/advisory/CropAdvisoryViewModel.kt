package com.krishinirnay.feature.advisory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.decision.ReasonOutcome
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.appStringsFor
import com.krishinirnay.core.designsystem.strings.dataSourceEstimated
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.explain.DecisionExplainer
import com.krishinirnay.core.fertilizer.FertilizerRecommendation
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * No dedicated repository — derives its recommendations straight from the same
 * [FieldStateRepository.fieldState] Dashboard/Alerts read, so the advice here always agrees
 * with the risk shown elsewhere. Purely a live projection of current sensor/decision state —
 * there's no user-owned completion state to track (these aren't tasks a farmer "finishes,"
 * they're guidance that changes on its own as conditions change).
 *
 * Phase 4B: the fertilizer task now reads [FieldState.decision]'s
 * [com.krishinirnay.core.data.model.DecisionOutput.fertilizerRecommendation] — computed
 * once, by [com.krishinirnay.core.data.composite.FieldDecisionResolver], not
 * recomputed here. This ViewModel no longer needs `ProfileRepository` at all.
 */
@HiltViewModel
class CropAdvisoryViewModel @Inject constructor(
    fieldStateRepository: FieldStateRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<CropAdvisoryUiState> = combine(
        fieldStateRepository.fieldState,
        settingsRepository.language,
    ) { fieldState, language -> fieldState.toAdvisoryUiState(appStringsFor(language)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CropAdvisoryUiState())
}

/** The measured or estimated value with its label, or plainly "not known" — never a 0% that nobody measured. */
private fun FieldState.wateringText(strings: AppStrings): String {
    val pct = sensors.usableMoisturePct?.toInt() ?: return strings.textFor(ReasonOutcome.MoistureNotKnown)
    val text = if (decision.waterStressRisk != RiskLevel.LOW) strings.advisoryIrrigateHighTemplate else strings.advisoryIrrigateLowTemplate
    val label = if (sensors.moistureSource == MoistureSource.ESTIMATED) " (${strings.dataSourceEstimated})" else ""
    return String.format(text, pct) + label
}

/** Only what the decision itself used: a photo it left out (too old, another crop) is not mentioned here either. */
private fun FieldState.cropHealthText(strings: AppStrings): String {
    val raised = setOf(RiskLevel.MEDIUM, RiskLevel.HIGH)
    val disease = decision.reasons.filterIsInstance<ReasonOutcome.CropHealthAssessed>().firstOrNull()?.diseaseName
    return when {
        decision.cropHealthRisk in raised && disease != null -> String.format(strings.advisoryPestWithDiseaseTemplate, strings.diseaseName(disease))
        decision.cropHealthRisk in raised || decision.pestRisk in raised -> strings.advisoryPestElevated
        decision.cropHealthRisk == RiskLevel.UNKNOWN && decision.pestRisk == RiskLevel.UNKNOWN -> strings.textFor(ReasonOutcome.CropHealthNotAssessed)
        else -> strings.advisoryPestNone
    }
}

private fun FieldState.toAdvisoryUiState(strings: AppStrings): CropAdvisoryUiState {
    // Absent only if this FieldState predates Phase 4B (e.g. a value restored from an
    // older cache entry) — never invented, honestly falls back to "need more data."
    val fertilizerRecommendation = decision.fertilizerRecommendation
        ?: FertilizerRecommendation.InsufficientData(listOf("nitrogen", "phosphorus", "potassium"))

    val tasks = listOf(
        AdvisoryTask(
            type = AdvisoryTaskType.IRRIGATE,
            detail = wateringText(strings),
        ),
        AdvisoryTask(
            type = AdvisoryTaskType.PEST_CONTROL,
            detail = cropHealthText(strings),
        ),
        AdvisoryTask(
            type = AdvisoryTaskType.FERTILIZER,
            detail = strings.textFor(fertilizerRecommendation),
        ),
    )
    return CropAdvisoryUiState(
        overallRisk = decision.overallRisk,
        confidencePct = (decision.confidence * 100).toInt(),
        explanation = DecisionExplainer.explain(decision, strings),
        isOnline = deviceStatus.isOnline,
        tasks = tasks,
    )
}
