package com.krishinirnay.feature.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.llm.ExplanationResult
import com.krishinirnay.core.llm.ExplanationService
import com.krishinirnay.core.llm.local.LocalLlmContextBuilder
import com.krishinirnay.core.llm.local.LocalLlmRepository
import com.krishinirnay.core.llm.local.LocalLlmResult
import com.krishinirnay.core.ml.WaterNeedModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The explanation itself is made on the phone by [com.krishinirnay.core.explain.DecisionExplainer] and needs no AI.
 * An AI may only say the same thing in other words, shown below it with a label. That is tried in order: (1) the Local LLM, grounded in the
 * same real profile/weather/market/decision data as the Chatbot (Phase 4E),
 * calling only this app's own server, never a cloud LLM; (2) cloud Gemini
 * (ExplanationService) only if SettingsRepository.cloudFallbackEnabled is
 * explicitly turned on (off by default) and the Local LLM didn't answer.
 * Nothing waits for it and no error is shown.
 *
 * [WaterNeedModel]'s second opinion is shown next to the decision and never changes it.
 */
@HiltViewModel
class AiInsightsViewModel @Inject constructor(
    private val fieldStateRepository: FieldStateRepository,
    private val profileRepository: ProfileRepository,
    private val weatherRepository: WeatherRepository,
    private val marketRepository: MarketRepository,
    private val settingsRepository: SettingsRepository,
    private val explanationService: ExplanationService,
    private val localLlmRepository: LocalLlmRepository,
    private val localLlmContextBuilder: LocalLlmContextBuilder,
    private val waterNeedModel: WaterNeedModel,
) : ViewModel() {

    private val _uiState = MutableStateFlow(InsightsUiState())
    val uiState: StateFlow<InsightsUiState> = _uiState.asStateFlow()

    private var polishedForRisk: RiskLevel? = null

    init {
        viewModelScope.launch {
            combine(fieldStateRepository.fieldState, profileRepository.profile) { state, profile -> profile to state.sensors }
                .collect { (profile, sensors) ->
                    val opinion = waterNeedModel.opinion(profile, sensors)
                    _uiState.update { it.copy(secondOpinion = opinion) }
                }
        }

        viewModelScope.launch {
            fieldStateRepository.fieldState.collect { state ->
                val stillFreshPolish = _uiState.value.isPolished && polishedForRisk == state.decision.overallRisk
                _uiState.update {
                    it.copy(
                        decision = state.decision,
                        polishedText = if (stillFreshPolish) it.polishedText else null,
                        isPolished = stillFreshPolish,
                    )
                }
            }
        }

        // Only re-request a polished explanation when the risk level itself
        // actually changes — not on every sensor fluctuation — to avoid
        // spamming the server on every Mock Mode tick.
        viewModelScope.launch {
            fieldStateRepository.fieldState
                .distinctUntilChangedBy { it.decision.overallRisk }
                .collect { state ->
                    polishedForRisk = state.decision.overallRisk

                    val context = localLlmContextBuilder.build(
                        fieldState = state,
                        profile = profileRepository.profile.value,
                        weather = weatherRepository.weather.value,
                        market = marketRepository.market.value,
                        language = settingsRepository.language.value,
                    )
                    val localResult = localLlmRepository.ask(
                        "Explain today's field status and recommendation simply.",
                        context,
                    )

                    val polished = when {
                        localResult is LocalLlmResult.Answered -> localResult.reply
                        settingsRepository.cloudFallbackEnabled.value -> {
                            val cloudResult = explanationService.polish(state)
                            (cloudResult as? ExplanationResult.Polished)?.text
                        }
                        else -> null
                    }

                    if (polished != null && polishedForRisk == state.decision.overallRisk) {
                        _uiState.update { it.copy(polishedText = polished, isPolished = true) }
                    }
                }
        }
    }
}
