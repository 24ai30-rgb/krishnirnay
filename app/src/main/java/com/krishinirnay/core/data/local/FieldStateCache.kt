package com.krishinirnay.core.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.audit.AuditReason
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.sensor.SensorProblem
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * DataStore-backed cache of the last known [FieldState] — the single
 * authority for what the UI shows on cold start / in Offline Mode.
 * Firebase Realtime Database's own disk persistence is a transport
 * optimization only and is never read directly by ViewModels; this
 * cache is. `history` is intentionally not persisted — session-depth
 * trend data re-populates from the live source each launch (see
 * docs/architecture.md's Analytics scoping note); persisting a
 * cropped history buffer isn't worth the extra schema surface.
 */
@Singleton
class FieldStateCache @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { ignoreUnknownKeys = true }

    // One slot per source. The Mock engine keeps ticking (and saving) even
    // while Live Mode is active, so a shared slot made Live Mode restore
    // simulated readings on the next launch as if they were real.
    suspend fun save(fieldState: FieldState) {
        dataStore.edit { it[keyFor(fieldState.dataSource)] = json.encodeToString(CachedFieldStateDto.serializer(), fieldState.toDto()) }
    }

    suspend fun load(source: AppMode): FieldState? {
        val raw = dataStore.data.map { it[keyFor(source)] }.first() ?: return null
        return runCatching { json.decodeFromString(CachedFieldStateDto.serializer(), raw).toDomain() }.getOrNull()
            // Installs from before the split can still hold a Mock state in the Live slot.
            ?.takeIf { it.dataSource == source }
    }

    private fun keyFor(source: AppMode) = if (source == AppMode.MOCK) Keys.CACHED_MOCK_FIELD_STATE else Keys.CACHED_FIELD_STATE

    private object Keys {
        val CACHED_FIELD_STATE = stringPreferencesKey("cached_field_state")
        val CACHED_MOCK_FIELD_STATE = stringPreferencesKey("cached_mock_field_state")
    }
}

@Serializable
private data class CachedFieldStateDto(
    val fieldId: String,
    val soilMoisturePct: Float,
    val temperatureC: Float? = null,
    val humidityPct: Float? = null,
    val nitrogenPpm: Float?,
    val phosphorusPpm: Float?,
    val potassiumPpm: Float?,
    val ph: Float?,
    val sensorTimestampMillis: Long,
    val deviceOnline: Boolean,
    val deviceLastSeenMillis: Long,
    val batteryPct: Int?,
    val overallRisk: String,
    val waterStressRisk: String,
    val heatRisk: String,
    val cropHealthRisk: String,
    val recommendation: String,
    val confidence: Float,
    val diseaseLabel: String?,
    val diseaseDisplayName: String?,
    val diseaseConfidence: Float?,
    val diseaseRiskLevel: String?,
    val diseaseModelVersion: String?,
    val diseaseScannedAtMillis: Long?,
    val dataSource: String,
    // Added in Phase 2 — defaulted so a cache written by an older build still decodes.
    val pestRisk: String = "UNKNOWN",
    val timing: String = "NoActionNeeded",
    val expectedBenefit: String = "Unknown",
    val pestDetected: Boolean? = null,
    val pestLabel: String? = null,
    val pestConfidence: Float? = null,
    val pestRiskLevel: String? = null,
    val pestModelVersion: String? = null,
    val pestScannedAtMillis: Long? = null,
    // Outcomes and reasons reuse the audit trail's own mapping, so a new one only has to be added there.
    val auditReasons: List<AuditReason> = emptyList(),
    val moistureSource: String = MoistureSource.SENSOR.name,
    val irrigationAction: String = IrrigationAction.UNKNOWN.name,
    val decisionId: String = "",
    val sensorProblems: List<SensorProblem> = emptyList(),
)

private fun FieldState.toDto() = CachedFieldStateDto(
    fieldId = fieldId,
    soilMoisturePct = sensors.soilMoisturePct,
    temperatureC = sensors.temperatureC,
    humidityPct = sensors.humidityPct,
    nitrogenPpm = sensors.nitrogenPpm,
    phosphorusPpm = sensors.phosphorusPpm,
    potassiumPpm = sensors.potassiumPpm,
    ph = sensors.ph,
    sensorTimestampMillis = sensors.timestamp.toEpochMilli(),
    deviceOnline = deviceStatus.isOnline,
    deviceLastSeenMillis = deviceStatus.lastSeenAt.toEpochMilli(),
    batteryPct = deviceStatus.batteryPct,
    overallRisk = decision.overallRisk.name,
    waterStressRisk = decision.waterStressRisk.name,
    heatRisk = decision.heatRisk.name,
    cropHealthRisk = decision.cropHealthRisk.name,
    recommendation = decision.recommendation.toString(),
    confidence = decision.confidence,
    diseaseLabel = diseaseResult?.label,
    diseaseDisplayName = diseaseResult?.displayName,
    diseaseConfidence = diseaseResult?.confidence,
    diseaseRiskLevel = diseaseResult?.riskLevel?.name,
    diseaseModelVersion = diseaseResult?.modelVersion,
    diseaseScannedAtMillis = diseaseResult?.scannedAt?.toEpochMilli(),
    dataSource = dataSource.name,
    pestRisk = decision.pestRisk.name,
    timing = decision.timing.toString(),
    expectedBenefit = decision.expectedBenefit.toString(),
    pestDetected = pestResult?.detected,
    pestLabel = pestResult?.label,
    pestConfidence = pestResult?.confidence,
    pestRiskLevel = pestResult?.riskLevel?.name,
    pestModelVersion = pestResult?.modelVersion,
    pestScannedAtMillis = pestResult?.scannedAt?.toEpochMilli(),
    auditReasons = decision.reasons.map { with(AuditMapper) { it.toAudit() } },
    moistureSource = sensors.moistureSource.name,
    irrigationAction = decision.irrigationAction.name,
    decisionId = decision.decisionId,
    sensorProblems = sensorProblems,
)

private fun CachedFieldStateDto.toDomain() = FieldState(
    fieldId = fieldId,
    sensors = SensorReading(
        soilMoisturePct = soilMoisturePct,
        temperatureC = temperatureC,
        humidityPct = humidityPct,
        nitrogenPpm = nitrogenPpm,
        phosphorusPpm = phosphorusPpm,
        potassiumPpm = potassiumPpm,
        ph = ph,
        timestamp = Instant.ofEpochMilli(sensorTimestampMillis),
        moistureSource = runCatching { MoistureSource.valueOf(moistureSource) }.getOrDefault(MoistureSource.NONE),
    ),
    deviceStatus = DeviceStatus(
        isOnline = deviceOnline,
        lastSeenAt = Instant.ofEpochMilli(deviceLastSeenMillis),
        batteryPct = batteryPct,
    ),
    decision = DecisionOutput(
        overallRisk = RiskLevel.valueOf(overallRisk),
        waterStressRisk = RiskLevel.valueOf(waterStressRisk),
        heatRisk = RiskLevel.valueOf(heatRisk),
        cropHealthRisk = RiskLevel.valueOf(cropHealthRisk),
        recommendation = AuditMapper.recommendationOf(recommendation),
        confidence = confidence,
        reasons = auditReasons.mapNotNull { with(AuditMapper) { it.toOutcome() } },
        pestRisk = runCatching { RiskLevel.valueOf(pestRisk) }.getOrDefault(RiskLevel.UNKNOWN),
        timing = AuditMapper.timingOf(timing),
        expectedBenefit = AuditMapper.benefitOf(expectedBenefit),
        irrigationAction = runCatching { IrrigationAction.valueOf(irrigationAction) }.getOrDefault(IrrigationAction.UNKNOWN),
        decisionId = decisionId,
    ),
    diseaseResult = if (diseaseLabel != null && diseaseDisplayName != null && diseaseConfidence != null &&
        diseaseRiskLevel != null && diseaseModelVersion != null && diseaseScannedAtMillis != null
    ) {
        DiseaseResult(
            label = diseaseLabel,
            displayName = diseaseDisplayName,
            confidence = diseaseConfidence,
            riskLevel = RiskLevel.valueOf(diseaseRiskLevel),
            modelVersion = diseaseModelVersion,
            scannedAt = Instant.ofEpochMilli(diseaseScannedAtMillis),
        )
    } else {
        null
    },
    pestResult = if (pestDetected != null && pestConfidence != null && pestRiskLevel != null &&
        pestModelVersion != null && pestScannedAtMillis != null
    ) {
        PestResult(
            detected = pestDetected,
            label = pestLabel,
            confidence = pestConfidence,
            riskLevel = RiskLevel.valueOf(pestRiskLevel),
            modelVersion = pestModelVersion,
            scannedAt = Instant.ofEpochMilli(pestScannedAtMillis),
        )
    } else {
        null
    },
    history = emptyList(),
    sensorProblems = sensorProblems,
    dataSource = AppMode.valueOf(dataSource),
)
