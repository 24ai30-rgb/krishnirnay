package com.krishinirnay.core.network.dto

import kotlinx.serialization.Serializable

@Serializable
data class LatestSensorResponseDto(
    val data: SensorDataDto? = null,
)

@Serializable
data class SensorDataDto(
    // null when the ESP32 runs soil-only (DHT11 disabled or failing).
    val temperature: Float? = null,
    val humidity: Float? = null,
    // null when the soil sensor is faulty or not calibrated.
    val soil_moisture: Float? = null,
    val timestamp: String? = null,
)