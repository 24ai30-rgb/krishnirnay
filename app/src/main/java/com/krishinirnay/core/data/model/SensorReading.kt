package com.krishinirnay.core.data.model

import java.time.Instant

/**
 * One reading of the field device, as the app's server passes it on.
 * NPK/pH are null when the device has no such sensor — always the case
 * with today's hardware and in Mock Mode. Temperature/humidity
 * are null when the air sensor (DHT11) is missing or failing — a
 * soil-only device — never filled in with a made-up value.
 */
data class SensorReading(
    val soilMoisturePct: Float,
    val temperatureC: Float?,
    val humidityPct: Float?,
    val nitrogenPpm: Float? = null,
    val phosphorusPpm: Float? = null,
    val potassiumPpm: Float? = null,
    val ph: Float? = null,
    val timestamp: Instant,
    /** Where [soilMoisturePct] comes from. With [MoistureSource.NONE] the number means nothing and must not be shown. */
    val moistureSource: MoistureSource = MoistureSource.SENSOR,
) {
    /** The moisture to show or use; null when there is none. */
    val usableMoisturePct: Float? get() = soilMoisturePct.takeUnless { moistureSource == MoistureSource.NONE }
}

enum class MoistureSource {
    /** Measured by the farmer's own soil sensor. */
    SENSOR,

    /** Worked out from weather, soil and crop (see core/waterbalance) — always labelled as an estimate. */
    ESTIMATED,

    /** No sensor value that can be trusted, and not enough facts for an estimate. */
    NONE,
}
