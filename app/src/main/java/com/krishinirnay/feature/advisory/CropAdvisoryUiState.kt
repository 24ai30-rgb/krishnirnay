package com.krishinirnay.feature.advisory

import com.krishinirnay.core.data.model.RiskLevel

enum class AdvisoryTaskType {
    IRRIGATE,
    PEST_CONTROL,
    FERTILIZER,
}

data class AdvisoryTask(
    val type: AdvisoryTaskType,
    val detail: String,
)

data class CropAdvisoryUiState(
    val overallRisk: RiskLevel = RiskLevel.UNKNOWN,
    val confidencePct: Int = 0,
    /** What to do and why, in 2 to 4 sentences. Empty only before the first value. */
    val explanation: List<String> = emptyList(),
    val isOnline: Boolean = true,
    val tasks: List<AdvisoryTask> = emptyList(),
)
