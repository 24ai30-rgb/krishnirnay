package com.krishinirnay.core.data.model

import com.krishinirnay.core.decision.RecommendationOutcome
import java.time.Instant

/**
 * Derived, never independently computed: `AlertGenerator` adds one when the engine's risk steps up or a scan
 * returns HIGH, so the Alerts screen always agrees with the Dashboard. Holds what happened, not a sentence:
 * the words are chosen on screen, in the language the farmer uses now.
 */
data class Alert(
    val id: String,
    val timestamp: Instant,
    val riskLevel: RiskLevel,
    val kind: AlertKind,
)

sealed interface AlertKind {
    data class RiskUp(val recommendation: RecommendationOutcome) : AlertKind
    data class Disease(val name: String, val confidence: Float) : AlertKind
    data class Pest(val name: String?, val confidence: Float) : AlertKind
}
