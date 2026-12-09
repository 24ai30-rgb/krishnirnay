package com.krishinirnay.core.network.dto

import kotlinx.serialization.Serializable

/** `GET v1/irrigation`: the pump screen, exactly as the ESP32 last reported it. */
@Serializable
data class IrrigationStateDto(
    val device: IrrigationDeviceDto? = null, // null until the ESP32 has reported once
    val command: IrrigationCommandDto? = null,
    val last_pump_on_at: Double? = null, // epoch seconds
    val events: List<IrrigationEventDto> = emptyList(),
)

@Serializable
data class IrrigationDeviceDto(
    val online: Boolean,
    val last_seen_s: Double,
    val mode: String, // "MANUAL" | "AUTO"
    val pump_on: Boolean,
    val pump_reason: String? = null,
    val pump_on_for_s: Double = 0.0,
    val raw: Int? = null,
    val moisture_pct: Double? = null, // null until calibrated, or on a sensor fault
    val soil_status: String? = null, // "DRY" | "NEEDS WATER" | "MOIST"
    val sensor_fault: String? = null,
    val calibrated: Boolean = false,
    val cal_dry: Int? = null,
    val cal_wet: Int? = null,
    val dry_threshold: Double,
    val target_threshold: Double,
    val max_runtime_s: Int,
    val cooldown_s: Int,
    val cooldown_left_s: Int = 0,
    val last_run_s: Double? = null,
    val last_stop_reason: String? = null,
)

@Serializable
data class IrrigationCommandDto(
    val id: String,
    val action: String,
    val state: String, // "pending" | "acked" | "rejected" | "expired"
    val result: String? = null,
)

@Serializable
data class IrrigationEventDto(
    val ts: Double,
    val message: String,
    val warning: Boolean = false,
)

@Serializable
data class IrrigationCommandRequestDto(
    val action: String,
    val mode: String? = null,
    val dry_threshold: Double? = null,
    val target_threshold: Double? = null,
    val max_runtime_s: Int? = null,
    val cooldown_s: Int? = null,
)
