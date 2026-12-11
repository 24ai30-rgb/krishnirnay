package com.krishinirnay.feature.dashboard

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.WeatherState
import java.time.Instant

data class DashboardUiState(
    /** Null only before the first value arrives. */
    val decision: DecisionOutput? = null,
    val overallRisk: RiskLevel = RiskLevel.UNKNOWN,
    val waterStressRisk: RiskLevel = RiskLevel.UNKNOWN,
    val heatRisk: RiskLevel = RiskLevel.UNKNOWN,
    val cropHealthRisk: RiskLevel = RiskLevel.UNKNOWN,
    val pestRisk: RiskLevel = RiskLevel.UNKNOWN,

    /** Null when unknown — shown as "—", never as 0. */
    val soilMoisturePct: Float? = null,
    val temperatureC: Float? = null,
    val humidityPct: Float? = null,

    val isDeviceOnline: Boolean = true,
    val lastSyncedAt: Instant = Instant.EPOCH,

    /** Live, cached, demo or estimated — always from the repositories, never worked out again in the screen. */
    val dataSourceStatus: DataSourceStatus = DataSourceStatus.LOADING,

    val profile: FarmerProfile? = null,
    val diseaseResult: DiseaseResult? = null,
    val pestResult: PestResult? = null,
    val weather: WeatherState? = null,
    val market: MarketState? = null,
)
