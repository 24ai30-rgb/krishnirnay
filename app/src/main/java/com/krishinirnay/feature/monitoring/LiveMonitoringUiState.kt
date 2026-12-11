package com.krishinirnay.feature.monitoring

import com.krishinirnay.core.data.model.DataSourceStatus
import java.time.Instant

data class LiveMonitoringUiState(
    val isOnline: Boolean = true,
    val batteryPct: Int? = null,
    // All null until the device has sent a real reading — shown as "—", never as 0.
    val soilMoisturePct: Float? = null,
    val temperatureC: Float? = null,
    val humidityPct: Float? = null,
    val ph: Float? = null,
    val lastUpdatedAt: Instant? = null,
    val status: DataSourceStatus = DataSourceStatus.LOADING,
)
