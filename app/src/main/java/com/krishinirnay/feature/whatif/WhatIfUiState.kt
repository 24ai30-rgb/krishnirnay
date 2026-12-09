package com.krishinirnay.feature.whatif

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.simulation.ScenarioBaseline
import com.krishinirnay.core.simulation.ScenarioInputs
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioResult
import java.time.Instant

/** Both actions evaluated on the same baseline and inputs, plus where (if anywhere) the run was saved. */
data class Comparison(
    val inputs: ScenarioInputs,
    val postIrrigationMoisturePct: Float,
    val wait: ScenarioResult,
    val irrigateNow: ScenarioResult,
    /** Audit Trail entry for this run; null if it could not be saved ([saveFailed]). */
    val auditEventId: String? = null,
    val saveFailed: Boolean = false,
)

sealed interface WhatIfBaseline {
    /** No real sensor reading exists yet (e.g. Live Mode before the first ESP32 reading) — nothing to simulate from. */
    data object Unavailable : WhatIfBaseline

    data class Ready(
        val baseline: ScenarioBaseline,
        /** The real, authoritative recommendation for the field right now. */
        val actualDecision: DecisionOutput,
        val dataSource: DataSourceStatus,
        val lastUpdated: Instant?,
        val rainAvailable: Boolean,
    ) : WhatIfBaseline
}

data class WhatIfUiState(
    val baseline: WhatIfBaseline = WhatIfBaseline.Unavailable,
    val inputs: ScenarioInputs? = null,
    val preset: ScenarioPreset = ScenarioPreset.CURRENT,
    val postIrrigationMoisturePct: Float = 0f,
    val comparison: Comparison? = null,
    val isRunning: Boolean = false,
    val validationError: String? = null,
    /** Set when a preset can't be applied (e.g. rain preset without weather data). */
    val notice: String? = null,
) {
    /** True when the shown comparison no longer matches the current inputs. */
    val comparisonStale: Boolean
        get() = comparison != null && (comparison.inputs != inputs || comparison.postIrrigationMoisturePct != postIrrigationMoisturePct)
}
