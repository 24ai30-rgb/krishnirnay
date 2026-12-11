package com.krishinirnay.core.data.composite

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.MarketInsight
import com.krishinirnay.core.decision.region.RegionCropRuleRegistry
import com.krishinirnay.core.decision.stormExpected
import com.krishinirnay.core.decision.toRainOutlook
import com.krishinirnay.core.fertilizer.FertilizerAdvisor
import com.krishinirnay.core.fertilizer.FertilizerDoses
import com.krishinirnay.core.fertilizer.FertilizerInput
import com.krishinirnay.core.ml.IrrigationModelOutput
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorHealth
import com.krishinirnay.core.sensor.SensorHealthState
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import com.krishinirnay.core.sensor.without
import com.krishinirnay.core.waterbalance.CropWaterTable
import com.krishinirnay.core.waterbalance.GrowthStage
import com.krishinirnay.core.waterbalance.SoilTexture
import com.krishinirnay.core.waterbalance.SoilWater
import com.krishinirnay.core.waterbalance.WaterBalance
import com.krishinirnay.core.waterbalance.Watering
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single place [com.krishinirnay.core.data.mock.MockFieldStateRepositoryImpl] and
 * [com.krishinirnay.core.data.network.LiveFieldStateRepositoryImpl] go through to reach
 * [DecisionEngine.evaluate] — this is what makes Mock and Live produce a decision through
 * the exact same pathway, with the exact same region/crop-stage/rain context, instead of
 * each repository independently (and possibly inconsistently) deciding how to build a
 * [DecisionInput]. Fixes the Phase 3 audit's Bug 1: previously every call site defaulted
 * `cropStage`/`rainOutlook`/`ruleSet`, so the region rule layer and rain-aware escalation
 * only ever ran in unit tests.
 *
 * Resolution rules — never invents a value, only uses the domain's existing
 * unavailable/default representation when data isn't there:
 * - Region + crop -> [com.krishinirnay.core.decision.region.RegionCropRuleSet] via
 *   [RegionCropRuleRegistry], keyed on [ProfileRepository]'s current
 *   `farmLocation.state` + `primaryCrop`. Falls back to
 *   [com.krishinirnay.core.decision.region.DefaultRuleSet] when the farmer hasn't set a
 *   usable location/crop, or when the pair isn't in the registry yet — never a guessed
 *   region.
 * - `cropStage` <- the same profile's `seedlingStage`, blank -> `null`.
 * - `rainOutlook` <- [WeatherRepository]'s current [com.krishinirnay.core.data.model.WeatherState]
 *   via [toRainOutlook] — `UNKNOWN` whenever weather is
 *   [com.krishinirnay.core.data.model.DataSourceStatus.UNAVAILABLE].
 *
 * Phase 4B: also builds a [FertilizerInput] from the same profile + sensors + rain
 * outlook + crop stage already resolved above, runs it through
 * [FertilizerAdvisor] (unchanged, still the only place fertilizer logic lives),
 * and passes the result straight into [DecisionEngine.evaluate] so it lands in the
 * one final [DecisionOutput] — never a second, UI-layer computation.
 *
 * Phase 4D: also reads [MarketRepository]'s current [MarketState] and, only when it
 * carries a real price ([DataSourceStatus.UNAVAILABLE] excluded), attaches a
 * [MarketInsight.PriceAvailable] snapshot — never a fabricated one.
 */
@Singleton
class FieldDecisionResolver @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val weatherRepository: WeatherRepository,
    private val marketRepository: MarketRepository,
    private val farm: FarmStores,
    private val doseTable: FertilizerDoses,
) {
    /** Mock Mode's sensor memory. It lives only as long as the app, so a demo fault never touches the real sensor's record. */
    private var mockHealth = SensorHealthState()
    private var mockHealthFrom = Instant.EPOCH

    /**
     * Looks at a raw reading before anything uses it: values that can't be right are taken out, and a missing soil
     * value is replaced by the water-balance estimate (marked as one) when there are enough facts for it.
     */
    suspend fun check(mode: AppMode, raw: SensorReading, lastSeenAt: Instant, now: Instant = Instant.now()): CheckedReading {
        val known = if (mode == AppMode.MOCK) mockHealthAt(raw.timestamp) else farm.sensorHealth.read()
        val measured = raw.moistureSource == MoistureSource.SENSOR
        val problems = when {
            measured -> {
                val result = SensorHealth.check(known, raw, lastSeenAt.toEpochMilli(), now.toEpochMilli())
                if (result.state != known) {
                    if (mode == AppMode.MOCK) mockHealth = result.state else farm.sensorHealth.update { result.state }
                }
                result.problems
            }
            // Nothing measured now, but this farm had a sensor before: it went silent.
            known.channels.isNotEmpty() -> listOf(SensorProblem(SensorKind.DEVICE, SensorFault.OFFLINE_TOO_LONG))
            // This farm has never had a sensor, so nothing can be broken.
            else -> emptyList()
        }
        val trusted = raw.without(problems).let { if (measured) it else it.copy(moistureSource = MoistureSource.NONE) }
        if (trusted.usableMoisturePct != null) return CheckedReading(trusted, problems)

        val estimate = estimateSoilWater(mode, now) as? SoilWater.Estimated
        return CheckedReading(
            if (estimate == null) trusted else trusted.copy(soilMoisturePct = estimate.percent, moistureSource = MoistureSource.ESTIMATED),
            problems,
        )
    }

    /** A demo scenario makes values jump on purpose: start the demo's sensor memory again from this moment. */
    fun restartMockSensor(health: SensorHealthState = SensorHealthState(), from: Instant = Instant.now()) {
        mockHealth = health
        mockHealthFrom = from
    }

    /** A reading from before the restart still belongs to the old scenario and is judged without a memory. */
    private fun mockHealthAt(time: Instant) = if (time < mockHealthFrom) SensorHealthState() else mockHealth

    /** The no-sensor estimate from weather, soil, crop and the farmer's waterings — or which fact is missing. */
    fun estimateSoilWater(mode: AppMode, now: Instant = Instant.now()): SoilWater {
        val profile = profileRepository.profile.value
        val weather = weatherRepository.weather.value
        val demo = mode == AppMode.MOCK
        // The demo farm: cotton on black soil, growing. Used only in Mock Mode for facts the farmer has not entered.
        val crop = Crop.from(profile.primaryCrop) ?: Crop.COTTON.takeIf { demo && profile.primaryCrop.isNullOrBlank() }
        return WaterBalance.estimate(
            crop = crop,
            soil = SoilTexture.from(profile.soilType) ?: SoilTexture.CLAY.takeIf { demo && profile.soilType.isBlank() },
            latitudeDeg = profile.farmLocation.latitude ?: weather.latitude,
            sowingDate = profile.sowingDate?.atZone(ZoneId.systemDefault())?.toLocalDate(),
            stage = CropWaterTable.stageFromText(profile.seedlingStage) ?: GrowthStage.DEVELOPMENT.takeIf { demo && profile.seedlingStage.isBlank() },
            days = weather.recentDays,
            waterings = farm.waterings.current.filter { it.demo == demo }.map {
                Watering(Instant.ofEpochMilli(it.atMillis).atZone(ZoneId.systemDefault()).toLocalDate(), depthMm(it.litres, profile.farmSizeAcres))
            },
        )
    }

    /** 1 litre on 1 m² is 1 mm. 1 acre = 4046.86 m². */
    private fun depthMm(litres: Float?, acres: Float): Float? =
        if (litres == null || acres <= 0f) null else litres / (acres * 4046.86f)

    fun evaluate(
        sensors: SensorReading,
        modelOutput: IrrigationModelOutput?,
        diseaseResult: DiseaseResult?,
        pestResult: PestResult?,
        deviceOnline: Boolean,
        sensorProblems: List<SensorProblem> = emptyList(),
    ): DecisionOutput {
        val profile = profileRepository.profile.value

        val ruleSet = RegionCropRuleRegistry.forRegionAndCrop(
            region = profile.farmLocation.state,
            crop = profile.primaryCrop,
        )

        val cropStage = profile.seedlingStage.ifBlank { null }
        val weather = weatherRepository.weather.value
        val rainOutlook = weather.toRainOutlook()

        val scansCountFrom = sensors.timestamp.minus(SCAN_COUNTS_DAYS, ChronoUnit.DAYS)
        val input = DecisionInput(
            sensors = sensors,
            modelOutput = modelOutput,
            diseaseResult = diseaseResult?.takeIf { it.scannedAt > scansCountFrom && it.isOf(profile.primaryCrop) },
            deviceOnline = deviceOnline,
            pestResult = pestResult?.takeIf { it.scannedAt > scansCountFrom },
            rainOutlook = rainOutlook,
            cropStage = cropStage,
            sensorProblems = sensorProblems,
            stormExpected = weather.stormExpected(),
        )

        val fertilizerRecommendation = FertilizerAdvisor.recommend(
            FertilizerInput(
                crop = profile.primaryCrop,
                cropVariety = profile.cropVariety.ifBlank { null },
                soilType = profile.soilType,
                cropStage = cropStage,
                farmAreaAcres = profile.farmSizeAcres,
                soilMoisturePct = sensors.usableMoisturePct,
                nitrogenPpm = sensors.nitrogenPpm,
                phosphorusPpm = sensors.phosphorusPpm,
                potassiumPpm = sensors.potassiumPpm,
                irrigationMethod = profile.irrigationMethod,
                rainOutlook = rainOutlook,
                soilCard = farm.soilCard.current.takeIf { it.hasNutrients },
                doseTable = doseTable.rows,
            ),
        )

        val marketInsight = marketRepository.market.value.toMarketInsight()

        val decision = DecisionEngine.evaluate(input, ruleSet, fertilizerRecommendation, marketInsight)
        return decision.copy(decisionId = decisionIdFor(decision, LocalDate.now()))
    }
}

/** An old photo says little about the plants today. Not an agronomic limit: after a week the app asks for a new photo. */
private const val SCAN_COUNTS_DAYS = 7L

/** A leaf of another crop says nothing about this field. When either crop is not known, the photo counts. */
private fun DiseaseResult.isOf(fieldCrop: String?): Boolean {
    val field = Crop.from(fieldCrop) ?: return true
    val scanned = Crop.from(displayName.substringBefore(" — ")) ?: return true
    return scanned == field
}

/** A reading after the checks, and what was wrong with the raw one. */
data class CheckedReading(val sensors: SensorReading, val problems: List<SensorProblem>)

/** The charts show what was measured: estimates and distrusted values are left out. */
fun List<SensorReading>.plusMeasured(reading: SensorReading, limit: Int): List<SensorReading> =
    if (reading.moistureSource == MoistureSource.SENSOR) (this + reading).takeLast(limit) else this

/** The same advice on the same day always gets the same id, also after a restart. */
internal fun decisionIdFor(decision: DecisionOutput, day: LocalDate): String =
    "d-${day.toString().replace("-", "")}-${decision.recommendation}-${decision.overallRisk}"

private fun MarketState.toMarketInsight(): MarketInsight {
    val modalPrice = currentPricePerQuintal
    return if (status != DataSourceStatus.UNAVAILABLE && modalPrice != null) {
        MarketInsight.PriceAvailable(
            crop = crop,
            market = market,
            modalPricePerQuintal = modalPrice,
            trend = trend,
            arrivalDate = arrivalDate,
        )
    } else {
        MarketInsight.Unavailable
    }
}
