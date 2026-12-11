package com.krishinirnay.core.audit

import kotlinx.serialization.Serializable

/**
 * One persisted, self-contained record of how a recommendation was produced. Everything is primitives/strings
 * (not the live domain types) so an old record keeps decoding after the app's classes change — see [SCHEMA_VERSION]
 * and the tolerant decoding in [AuditStore]. Nothing here is ever inferred after the fact: values are copied from
 * the data that actually fed the decision at that moment.
 */
@Serializable
data class AuditEvent(
    val eventId: String,
    val schemaVersion: Int = SCHEMA_VERSION,
    val createdAtMillis: Long,
    val eventType: AuditEventType,
    val fieldId: String,
    val crop: String? = null,
    val cropStage: String? = null,
    /** `LIVE`, `CACHED` or `MOCK` — [com.krishinirnay.core.data.model.DataSourceStatus] name of the sensor feed. */
    val dataSource: String,
    val inputs: AuditInputs,
    val modelOutputs: AuditModelOutputs = AuditModelOutputs(),
    val decision: AuditDecision,
    /** [DataQualityWarning] names. */
    val dataQuality: List<String> = emptyList(),
    /** Non-null only for [AuditEventType.SIMULATION]. */
    val simulation: AuditSimulation? = null,
) {
    val isSimulation: Boolean get() = eventType == AuditEventType.SIMULATION

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/** A real field recommendation vs. a hypothetical what-if. Never mixed. */
@Serializable
enum class AuditEventType { FIELD_DECISION, SIMULATION }

@Serializable
data class AuditInputs(
    val soilMoisturePct: Float,
    /** [com.krishinirnay.core.data.model.MoistureSource] name; null on records from before it was kept (those were measured). */
    val moistureSource: String? = null,
    // null = not measured (soil-only device) — recorded as missing, never as a number.
    val temperatureC: Float? = null,
    val humidityPct: Float? = null,
    val nitrogenPpm: Float? = null,
    val phosphorusPpm: Float? = null,
    val potassiumPpm: Float? = null,
    val ph: Float? = null,
    /** Timestamp carried by the sensor reading itself; null for simulated inputs. */
    val sensorTimestampMillis: Long? = null,
    val sensorAgeMinutes: Long? = null,
    val deviceOnline: Boolean = true,
    /** [com.krishinirnay.core.decision.RainOutlook] name. */
    val rainOutlook: String,
    /** [com.krishinirnay.core.data.model.DataSourceStatus] name of the weather used, if known. */
    val weatherStatus: String? = null,
    val rainChancePct: Int? = null,
)

@Serializable
data class AuditModelOutputs(
    val disease: AuditScan? = null,
    val pest: AuditScan? = null,
)

/** A disease or pest scan result as it existed at decision time (confidence is the model's own, never recomputed). */
@Serializable
data class AuditScan(
    val label: String?,
    val displayName: String? = null,
    val detected: Boolean? = null,
    val confidence: Float,
    val risk: String,
    val modelVersion: String,
    val scannedAtMillis: Long,
)

@Serializable
data class AuditDecision(
    val overallRisk: String,
    val waterStressRisk: String,
    val heatRisk: String,
    val cropHealthRisk: String,
    val pestRisk: String,
    /** [com.krishinirnay.core.decision.RecommendationOutcome] name. */
    val recommendation: String,
    val timing: String,
    val expectedBenefit: String,
    val reasons: List<AuditReason> = emptyList(),
    val triggeredRules: List<String> = emptyList(),
    val ruleSetLabel: String = "",
    val engineVersion: String = "",
    /** [com.krishinirnay.core.data.model.DecisionOutput.decisionId]; empty in records made before it existed. */
    val decisionId: String = "",
)

/** Structured form of a [com.krishinirnay.core.decision.ReasonOutcome], so the UI can localise it with existing strings. */
@Serializable
data class AuditReason(
    val code: String,
    val value: Float? = null,
    val risk: String? = null,
    val name: String? = null,
    val pct: Int? = null,
)

@Serializable
data class AuditSimulation(
    val preset: String,
    val changedFields: List<String>,
    val baselineInputs: AuditInputs,
    /** The actual field decision at the moment the scenario was run. */
    val baselineDecision: AuditDecision,
    /** Id of the real [AuditEventType.FIELD_DECISION] event this scenario started from, if one was recorded. */
    val baselineEventId: String? = null,
    /** Result of the *other* action(s) evaluated on the same baseline, e.g. irrigate-now vs. wait. */
    val alternatives: List<AuditAlternative> = emptyList(),
    /** [com.krishinirnay.core.simulation.ScenarioCaveat] names. */
    val caveats: List<String> = emptyList(),
    /** Always a rule-based estimate — the app has no validated outcome model. */
    val resultKind: String = RESULT_KIND_RULE_BASED,
) {
    companion object {
        const val RESULT_KIND_RULE_BASED = "RULE_BASED_SCENARIO_ESTIMATE"
    }
}

@Serializable
data class AuditAlternative(
    /** [com.krishinirnay.core.simulation.ScenarioAction] name. */
    val action: String,
    val inputs: AuditInputs,
    val decision: AuditDecision,
)

/** Reasons a record should be read with caution. Names are stored in [AuditEvent.dataQuality]. */
enum class DataQualityWarning {
    DEMO_DATA,
    SENSOR_NOT_LIVE,
    SENSOR_STALE,
    DEVICE_OFFLINE,
    NO_DISEASE_SCAN,
    NO_PEST_SCAN,
    WEATHER_UNAVAILABLE,
    NO_CROP_PROFILE,
}
