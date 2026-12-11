package com.krishinirnay.feature.insights

import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.ml.WaterOpinion

data class InsightsUiState(
    val decision: DecisionOutput? = null,
    /** The same explanation in an AI's words, when one answered. Never shown instead of the app's own text. */
    val polishedText: String? = null,
    val isPolished: Boolean = false,
    val secondOpinion: WaterOpinion? = null,
)
