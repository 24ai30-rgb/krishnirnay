package com.krishinirnay.core.data.model

import java.time.Instant

/**
 * Mirrors the Firebase Realtime Database schema 1:1 (see
 * docs/firebase-schema.md `/devices/{deviceId}/latest`) so the
 * Firebase-backed repository implementation is a straight parse, no
 * remapping layer. NPK/pH are nullable Phase 2 sensors — absent on
 * Phase 1 hardware and on every Mock Mode reading. Temperature/humidity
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
