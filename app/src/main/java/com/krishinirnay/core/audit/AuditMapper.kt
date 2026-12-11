package com.krishinirnay.core.audit

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SyncStatus
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.model.toDataSourceStatus
import com.krishinirnay.core.decision.BenefitOutcome
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.ReasonOutcome
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.decision.TimingOutcome
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import com.krishinirnay.core.simulation.ScenarioBaseline
import com.krishinirnay.core.simulation.ScenarioInputs
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioResult
import java.time.Duration
import java.time.Instant

/** Pure conversion of live domain objects into [AuditEvent]s (and back to the domain types the UI already renders). */
object AuditMapper {

    /** A sensor reading older than this is flagged as stale in the audit record. */
    const val SENSOR_STALE_AFTER_MINUTES = 30L

    /** True once a real (or Mock Mode) reading has produced a decision — the Live placeholder state is all-UNKNOWN. */
    fun hasDecision(state: FieldState): Boolean = state.decision.overallRisk != RiskLevel.UNKNOWN

    fun fieldDecision(
        eventId: String,
        now: Instant,
        state: FieldState,
        sync: SyncStatus,
        crop: String?,
        cropStage: String?,
        weather: WeatherState?,
        rainOutlook: RainOutlook,
    ): AuditEvent {
        val source = sync.toDataSourceStatus()
        val ageMinutes = Duration.between(state.sensors.timestamp, now).toMinutes().coerceAtLeast(0)
        return AuditEvent(
            eventId = eventId,
            createdAtMillis = now.toEpochMilli(),
            eventType = AuditEventType.FIELD_DECISION,
            fieldId = state.fieldId,
            crop = crop,
            cropStage = cropStage,
            dataSource = source.name,
            inputs = AuditInputs(
                soilMoisturePct = state.sensors.soilMoisturePct,
                moistureSource = state.sensors.moistureSource.name,
                temperatureC = state.sensors.temperatureC,
                humidityPct = state.sensors.humidityPct,
                nitrogenPpm = state.sensors.nitrogenPpm,
                phosphorusPpm = state.sensors.phosphorusPpm,
                potassiumPpm = state.sensors.potassiumPpm,
                ph = state.sensors.ph,
                sensorTimestampMillis = state.sensors.timestamp.toEpochMilli(),
                sensorAgeMinutes = ageMinutes,
                deviceOnline = state.deviceStatus.isOnline,
                rainOutlook = rainOutlook.name,
                weatherStatus = weather?.status?.name,
                rainChancePct = weather?.takeIf { it.status != DataSourceStatus.UNAVAILABLE }?.rainChancePct,
            ),
            modelOutputs = AuditModelOutputs(
                disease = state.diseaseResult?.toAudit(),
                pest = state.pestResult?.toAudit(),
            ),
            decision = state.decision.toAudit(),
            dataQuality = dataQuality(
                source = source,
                ageMinutes = ageMinutes,
                deviceOnline = state.deviceStatus.isOnline,
                hasDisease = state.diseaseResult != null,
                hasPest = state.pestResult != null,
                rainOutlook = rainOutlook,
                crop = crop,
            ),
        )
    }

    /**
     * [primary] is the scenario with the inputs exactly as the farmer set them; [alternatives] are the other actions
     * evaluated on the same baseline. [baselineDecision] is the real, authoritative field decision at run time.
     */
    fun simulation(
        eventId: String,
        now: Instant,
        fieldId: String,
        source: DataSourceStatus,
        crop: String?,
        baseline: ScenarioBaseline,
        baselineDecision: DecisionOutput,
        baselineEventId: String?,
        preset: ScenarioPreset,
        primary: ScenarioResult,
        alternatives: List<ScenarioResult>,
        weather: WeatherState?,
    ): AuditEvent {
        val baselineInputs = baseline.toInputs().toAudit(baseline, weather, simulated = true)
        val caveats = (primary.caveats + alternatives.flatMap { it.caveats }).map { it.name }.distinct()
        return AuditEvent(
            eventId = eventId,
            createdAtMillis = now.toEpochMilli(),
            eventType = AuditEventType.SIMULATION,
            fieldId = fieldId,
            crop = crop,
            cropStage = baseline.cropStage,
            dataSource = source.name,
            inputs = primary.inputs.toAudit(baseline, weather, simulated = true),
            modelOutputs = AuditModelOutputs(
                disease = baseline.diseaseResult?.toAudit(),
                pest = baseline.pestResult?.toAudit(),
            ),
            decision = primary.decision.toAudit(),
            dataQuality = caveats,
            simulation = AuditSimulation(
                preset = preset.name,
                changedFields = primary.changedFields.map { it.name },
                baselineInputs = baselineInputs,
                baselineDecision = baselineDecision.toAudit(),
                baselineEventId = baselineEventId,
                alternatives = alternatives.map {
                    AuditAlternative(it.action.name, it.inputs.toAudit(baseline, weather, simulated = true), it.decision.toAudit())
                },
                caveats = caveats,
            ),
        )
    }

    fun dataQuality(
        source: DataSourceStatus,
        ageMinutes: Long,
        deviceOnline: Boolean,
        hasDisease: Boolean,
        hasPest: Boolean,
        rainOutlook: RainOutlook,
        crop: String?,
    ): List<String> = buildList {
        when (source) {
            DataSourceStatus.MOCK -> add(DataQualityWarning.DEMO_DATA)
            DataSourceStatus.LIVE -> Unit
            else -> add(DataQualityWarning.SENSOR_NOT_LIVE)
        }
        if (source != DataSourceStatus.MOCK && ageMinutes > SENSOR_STALE_AFTER_MINUTES) add(DataQualityWarning.SENSOR_STALE)
        if (!deviceOnline) add(DataQualityWarning.DEVICE_OFFLINE)
        if (!hasDisease) add(DataQualityWarning.NO_DISEASE_SCAN)
        if (!hasPest) add(DataQualityWarning.NO_PEST_SCAN)
        if (rainOutlook == RainOutlook.UNKNOWN) add(DataQualityWarning.WEATHER_UNAVAILABLE)
        if (crop.isNullOrBlank()) add(DataQualityWarning.NO_CROP_PROFILE)
    }.map { it.name }

    // ---- domain -> audit -------------------------------------------------------------------------------------

    private fun ScenarioInputs.toAudit(baseline: ScenarioBaseline, weather: WeatherState?, simulated: Boolean) = AuditInputs(
        soilMoisturePct = soilMoisturePct,
        temperatureC = temperatureC,
        humidityPct = humidityPct,
        nitrogenPpm = baseline.sensors.nitrogenPpm,
        phosphorusPpm = baseline.sensors.phosphorusPpm,
        potassiumPpm = baseline.sensors.potassiumPpm,
        ph = baseline.sensors.ph,
        sensorTimestampMillis = if (simulated) null else baseline.sensors.timestamp.toEpochMilli(),
        deviceOnline = baseline.deviceOnline,
        rainOutlook = rainOutlook.name,
        weatherStatus = weather?.status?.name,
        rainChancePct = weather?.takeIf { it.status != DataSourceStatus.UNAVAILABLE }?.rainChancePct,
    )

    private fun DiseaseResult.toAudit() = AuditScan(
        label = label,
        displayName = displayName,
        confidence = confidence,
        risk = riskLevel.name,
        modelVersion = modelVersion,
        scannedAtMillis = scannedAt.toEpochMilli(),
    )

    private fun PestResult.toAudit() = AuditScan(
        label = label,
        detected = detected,
        confidence = confidence,
        risk = riskLevel.name,
        modelVersion = modelVersion,
        scannedAtMillis = scannedAt.toEpochMilli(),
    )

    fun DecisionOutput.toAudit() = AuditDecision(
        overallRisk = overallRisk.name,
        waterStressRisk = waterStressRisk.name,
        heatRisk = heatRisk.name,
        cropHealthRisk = cropHealthRisk.name,
        pestRisk = pestRisk.name,
        recommendation = recommendation.toString(),
        timing = timing.toString(),
        expectedBenefit = expectedBenefit.toString(),
        reasons = reasons.map { it.toAudit() },
        triggeredRules = triggeredRules,
        ruleSetLabel = ruleSetLabel,
        engineVersion = engineVersion,
        decisionId = decisionId,
    )

    fun ReasonOutcome.toAudit(): AuditReason = when (this) {
        is ReasonOutcome.SoilMoisture -> AuditReason("SOIL_MOISTURE", value = pct, risk = risk.name)
        is ReasonOutcome.ModelPrediction -> AuditReason("MODEL_PREDICTION", risk = risk.name, pct = confidencePct)
        is ReasonOutcome.Temperature -> AuditReason("TEMPERATURE", value = celsius, risk = risk.name)
        ReasonOutcome.CropHealthNotAssessed -> AuditReason("CROP_HEALTH_NOT_ASSESSED")
        is ReasonOutcome.CropHealthAssessed -> AuditReason("CROP_HEALTH_ASSESSED", risk = risk.name, name = diseaseName)
        ReasonOutcome.DeviceOffline -> AuditReason("DEVICE_OFFLINE")
        ReasonOutcome.PestNotAssessed -> AuditReason("PEST_NOT_ASSESSED")
        is ReasonOutcome.PestAssessed -> AuditReason("PEST_ASSESSED", risk = risk.name, name = pestName)
        ReasonOutcome.RainExpectedSoon -> AuditReason("RAIN_EXPECTED_SOON")
        is ReasonOutcome.EstimatedMoisture -> AuditReason("ESTIMATED_MOISTURE", value = pct, risk = risk.name)
        ReasonOutcome.MoistureNotKnown -> AuditReason("MOISTURE_NOT_KNOWN")
        is ReasonOutcome.SensorNotTrusted -> AuditReason("SENSOR_NOT_TRUSTED", name = "${problem.sensor.name}:${problem.fault.name}")
        ReasonOutcome.StormExpected -> AuditReason("STORM_EXPECTED")
    }

    // ---- audit -> domain (for localised rendering with the existing AppStrings.textFor) ----------------------

    fun riskOf(name: String?): RiskLevel = RiskLevel.entries.firstOrNull { it.name == name } ?: RiskLevel.UNKNOWN

    fun AuditReason.toOutcome(): ReasonOutcome? = when (code) {
        "SOIL_MOISTURE" -> value?.let { ReasonOutcome.SoilMoisture(it, riskOf(risk)) }
        "MODEL_PREDICTION" -> ReasonOutcome.ModelPrediction(riskOf(risk), pct ?: 0)
        "TEMPERATURE" -> value?.let { ReasonOutcome.Temperature(it, riskOf(risk)) }
        "CROP_HEALTH_NOT_ASSESSED" -> ReasonOutcome.CropHealthNotAssessed
        "CROP_HEALTH_ASSESSED" -> ReasonOutcome.CropHealthAssessed(name, riskOf(risk))
        "DEVICE_OFFLINE" -> ReasonOutcome.DeviceOffline
        "PEST_NOT_ASSESSED" -> ReasonOutcome.PestNotAssessed
        "PEST_ASSESSED" -> ReasonOutcome.PestAssessed(name, riskOf(risk))
        "RAIN_EXPECTED_SOON" -> ReasonOutcome.RainExpectedSoon
        "ESTIMATED_MOISTURE" -> value?.let { ReasonOutcome.EstimatedMoisture(it, riskOf(risk)) }
        "MOISTURE_NOT_KNOWN" -> ReasonOutcome.MoistureNotKnown
        "SENSOR_NOT_TRUSTED" -> runCatching {
            val (sensor, fault) = name.orEmpty().split(":")
            ReasonOutcome.SensorNotTrusted(SensorProblem(SensorKind.valueOf(sensor), SensorFault.valueOf(fault)))
        }.getOrNull()
        "STORM_EXPECTED" -> ReasonOutcome.StormExpected
        else -> null // unknown code from a newer schema: skipped rather than guessed
    }

    fun recommendationOf(name: String): RecommendationOutcome = RECOMMENDATIONS[name] ?: RecommendationOutcome.NotEnoughData

    fun timingOf(name: String): TimingOutcome = TIMINGS[name] ?: TimingOutcome.NoActionNeeded

    fun benefitOf(name: String): BenefitOutcome = BENEFITS[name] ?: BenefitOutcome.Unknown

    private val RECOMMENDATIONS: Map<String, RecommendationOutcome> = listOf(
        RecommendationOutcome.IrrigateSevere, RecommendationOutcome.IrrigateWaterHigh,
        RecommendationOutcome.ShadeOrIrrigateHeat, RecommendationOutcome.ReviewCropHealthHigh,
        RecommendationOutcome.PlanIrrigationSoon, RecommendationOutcome.MonitorTemperature,
        RecommendationOutcome.ReviewCropHealthModerate, RecommendationOutcome.HealthyRange,
        RecommendationOutcome.NotEnoughData, RecommendationOutcome.TreatPestDetected,
        RecommendationOutcome.MonitorPestRisk, RecommendationOutcome.SkipIrrigationRain,
        RecommendationOutcome.NoIrrigationNeeded,
    ).associateBy { it.toString() }

    private val TIMINGS: Map<String, TimingOutcome> = listOf(
        TimingOutcome.Immediate, TimingOutcome.ThisEvening, TimingOutcome.Within24Hours,
        TimingOutcome.Within3Days, TimingOutcome.NoActionNeeded,
    ).associateBy { it.toString() }

    private val BENEFITS: Map<String, BenefitOutcome> = listOf(
        BenefitOutcome.PreventCropLoss, BenefitOutcome.ImprovedYield,
        BenefitOutcome.HealthyGrowthContinues, BenefitOutcome.Unknown,
    ).associateBy { it.toString() }
}
