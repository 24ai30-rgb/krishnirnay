package com.krishinirnay.feature.dashboard

import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.model.SyncStatus
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.decision.RecommendationOutcome
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Dashboard must show exactly the risk the Decision Engine decided. It once mixed in a separate risk model here and
 * could turn a pest-driven HIGH into that model's LOW. Now nothing but the engine's decision goes in, so these tests
 * also pin that a raw sensor value on the screen can never change the risk next to it.
 */
class DashboardViewModelTest {

    private fun sensors(moisturePct: Float = 50f, temperatureC: Float = 25f) = SensorReading(
        soilMoisturePct = moisturePct,
        temperatureC = temperatureC,
        humidityPct = 55f,
        timestamp = Instant.EPOCH,
    )

    private fun decision(overallRisk: RiskLevel, pestRisk: RiskLevel = RiskLevel.UNKNOWN) = DecisionOutput(
        overallRisk = overallRisk,
        waterStressRisk = RiskLevel.LOW,
        heatRisk = RiskLevel.LOW,
        cropHealthRisk = RiskLevel.UNKNOWN,
        recommendation = RecommendationOutcome.HealthyRange,
        confidence = 1f,
        reasons = emptyList(),
        pestRisk = pestRisk,
    )

    private fun fieldState(overallRisk: RiskLevel, pestRisk: RiskLevel = RiskLevel.UNKNOWN) = FieldState(
        fieldId = "test-field",
        sensors = sensors(),
        deviceStatus = DeviceStatus(isOnline = true, lastSeenAt = Instant.EPOCH),
        decision = decision(overallRisk, pestRisk),
        dataSource = AppMode.LIVE,
    )

    private val syncStatus = SyncStatus(isOnline = true, lastSyncedAt = Instant.EPOCH, source = AppMode.LIVE)
    private val profile = FarmerProfile(name = "Test", phone = "0", location = "", farmSizeAcres = 1f, crops = listOf("Cotton"))
    private val weather = WeatherState(
        locationLabel = "", currentTempC = 28, condition = WeatherCondition.CLOUDY, windKph = 0,
        humidityPct = 50, rainChancePct = 0, rainInHoursLabel = "-", daily = emptyList(),
        status = DataSourceStatus.UNAVAILABLE,
    )
    private val market = MarketState(
        crop = "Cotton", market = null, location = null, currentPricePerQuintal = null,
        minPricePerQuintal = null, maxPricePerQuintal = null, averagePricePerQuintal = null,
        fetchedAt = null, source = null, status = DataSourceStatus.UNAVAILABLE,
    )

    private fun uiStateFor(fieldState: FieldState) =
        fieldState.toDashboardUiState(syncStatus = syncStatus, profile = profile, weather = weather, market = market)

    @Test
    fun `every risk level of the decision is shown unchanged`() {
        RiskLevel.entries.forEach { assertEquals(it, uiStateFor(fieldState(overallRisk = it)).overallRisk) }
    }

    @Test
    fun `a pest-driven HIGH decision is shown as HIGH with its pest risk`() {
        val uiState = uiStateFor(fieldState(overallRisk = RiskLevel.HIGH, pestRisk = RiskLevel.HIGH))
        assertEquals(RiskLevel.HIGH, uiState.overallRisk)
        assertEquals(RiskLevel.HIGH, uiState.pestRisk)
    }

    @Test
    fun `a dry and hot raw reading does not override the engine on the screen`() {
        val state = fieldState(overallRisk = RiskLevel.MEDIUM).copy(sensors = sensors(moisturePct = 5f, temperatureC = 45f))
        val uiState = uiStateFor(state)
        assertEquals(RiskLevel.MEDIUM, uiState.overallRisk)
        assertEquals(RiskLevel.LOW, uiState.waterStressRisk)
    }

    @Test
    fun `an estimate is labelled and an unknown moisture is not a number`() {
        val estimated = fieldState(RiskLevel.LOW).let { it.copy(sensors = it.sensors.copy(moistureSource = MoistureSource.ESTIMATED)) }
        assertEquals(DataSourceStatus.ESTIMATED, uiStateFor(estimated).dataSourceStatus)
        val unknown = fieldState(RiskLevel.LOW).let { it.copy(sensors = it.sensors.copy(moistureSource = MoistureSource.NONE)) }
        assertEquals(null, uiStateFor(unknown).soilMoisturePct)
    }
}
