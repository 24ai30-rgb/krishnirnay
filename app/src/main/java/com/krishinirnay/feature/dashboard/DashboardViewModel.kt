package com.krishinirnay.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SyncStatus
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.model.toDataSourceStatus
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DashboardViewModel @Inject constructor(
    fieldStateRepository: FieldStateRepository,
    profileRepository: ProfileRepository,
    private val weatherRepository: WeatherRepository,
    private val marketRepository: MarketRepository,
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = combine(
        fieldStateRepository.fieldState,
        fieldStateRepository.syncStatus,
        profileRepository.profile,
        weatherRepository.weather,
        marketRepository.market,
    ) { fieldState, syncStatus, profile, weather, market ->
        fieldState.toDashboardUiState(syncStatus, profile, weather, market)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    /** Goes through the repository, so the result lands in the one shared WeatherState. */
    fun retryWeather() {
        viewModelScope.launch { weatherRepository.refresh() }
    }

    fun retryMarket() {
        viewModelScope.launch { marketRepository.refresh() }
    }
}

/**
 * The Dashboard shows the Decision Engine's own risks and nothing else. It used to mix in the server's risk model and
 * a second set of moisture limits here, which could disagree with Alerts, the audit trail and the engine itself.
 */
internal fun FieldState.toDashboardUiState(
    syncStatus: SyncStatus,
    profile: FarmerProfile,
    weather: WeatherState,
    market: MarketState,
): DashboardUiState {
    val source = syncStatus.toDataSourceStatus()
    val hasReading = source != DataSourceStatus.NO_DATA
    return DashboardUiState(
        decision = decision,
        overallRisk = decision.overallRisk,
        waterStressRisk = decision.waterStressRisk,
        heatRisk = decision.heatRisk,
        cropHealthRisk = decision.cropHealthRisk,
        pestRisk = decision.pestRisk,
        soilMoisturePct = sensors.usableMoisturePct,
        temperatureC = sensors.temperatureC.takeIf { hasReading },
        humidityPct = sensors.humidityPct.takeIf { hasReading },
        isDeviceOnline = deviceStatus.isOnline,
        lastSyncedAt = deviceStatus.lastSeenAt,
        dataSourceStatus = if (sensors.moistureSource == MoistureSource.ESTIMATED) DataSourceStatus.ESTIMATED else source,
        profile = profile,
        diseaseResult = diseaseResult,
        pestResult = pestResult,
        weather = weather,
        market = market,
    )
}
