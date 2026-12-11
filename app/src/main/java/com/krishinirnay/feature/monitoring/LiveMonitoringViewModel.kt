package com.krishinirnay.feature.monitoring

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.toDataSourceStatus
import com.krishinirnay.core.data.repository.FieldStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class LiveMonitoringViewModel @Inject constructor(
    fieldStateRepository: FieldStateRepository,
) : ViewModel() {

    val uiState: StateFlow<LiveMonitoringUiState> = combine(
        fieldStateRepository.fieldState,
        fieldStateRepository.syncStatus,
    ) { field, sync -> field.toLiveMonitoringUiState(sync.toDataSourceStatus()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveMonitoringUiState())
}

private fun FieldState.toLiveMonitoringUiState(source: DataSourceStatus): LiveMonitoringUiState {
    val status = if (sensors.moistureSource == MoistureSource.ESTIMATED) DataSourceStatus.ESTIMATED else source
    return if (source == DataSourceStatus.NO_DATA) {
        LiveMonitoringUiState(isOnline = deviceStatus.isOnline, soilMoisturePct = sensors.usableMoisturePct, status = status)
    } else {
        LiveMonitoringUiState(
            isOnline = deviceStatus.isOnline,
            batteryPct = deviceStatus.batteryPct,
            soilMoisturePct = sensors.usableMoisturePct,
            temperatureC = sensors.temperatureC,
            humidityPct = sensors.humidityPct,
            ph = sensors.ph,
            lastUpdatedAt = sensors.timestamp,
            status = status,
        )
    }
}
