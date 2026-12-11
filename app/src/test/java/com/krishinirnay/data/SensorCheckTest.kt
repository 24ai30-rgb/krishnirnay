package com.krishinirnay.data

import com.krishinirnay.core.data.composite.FieldDecisionResolver
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.FarmLocation
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.data.repository.ProfileRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.stormExpected
import com.krishinirnay.core.decision.toRainOutlook
import com.krishinirnay.core.fertilizer.FertilizerDoses
import com.krishinirnay.core.fertilizer.FertilizerRecommendation
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import com.krishinirnay.core.waterbalance.MissingFact
import com.krishinirnay.core.waterbalance.PastDay
import com.krishinirnay.core.waterbalance.SoilWater
import com.krishinirnay.fertilizer.doseTable
import com.krishinirnay.testutil.InMemoryDataStore
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The path from a raw reading to the one a decision may use: health check, then estimate, else honestly nothing. */
class SensorCheckTest {
    private val now: Instant = Instant.now().truncatedTo(ChronoUnit.SECONDS)
    private val store = InMemoryDataStore()

    private val rainyPast = (30L downTo 1L).map { PastDay(LocalDate.now().minusDays(it), 31f, 22f, if (it in 4L..6L) 90f else 0f) }

    private fun weather(
        past: List<PastDay> = rainyPast,
        condition: WeatherCondition = WeatherCondition.SUNNY,
        rainChance: Int = 10,
        status: DataSourceStatus = DataSourceStatus.LIVE,
        fetchedAt: Instant? = now,
    ) = WeatherState(
        locationLabel = "", currentTempC = 30, condition = condition, windKph = 5, humidityPct = 50, rainChancePct = rainChance,
        rainInHoursLabel = "24", daily = emptyList(), status = status, recentDays = past, latitude = 21.1, fetchedAt = fetchedAt,
    )

    private fun TestScope.farm() = FarmStores(store, backgroundScope)

    private fun resolver(farm: FarmStores, forecast: WeatherState = weather(), crop: String = "Cotton"): FieldDecisionResolver {
        val farmer = FarmerProfile("T", "0", "", 1f, listOf(crop), soilType = "Black Soil", seedlingStage = "Flowering", farmLocation = FarmLocation("Maharashtra"))
        val noPrice = MarketState(crop, null, null, null, null, null, null, null, null, DataSourceStatus.UNAVAILABLE)
        return FieldDecisionResolver(
            mockk<ProfileRepository> { every { profile } returns MutableStateFlow(farmer) },
            mockk<WeatherRepository> { every { weather } returns MutableStateFlow(forecast) },
            mockk<MarketRepository> { every { market } returns MutableStateFlow(noPrice) },
            farm,
            mockk<FertilizerDoses> { every { rows } returns doseTable },
        )
    }

    private fun raw(soil: Float, at: Instant = now, source: MoistureSource = MoistureSource.SENSOR) =
        SensorReading(soil, 28f, 55f, timestamp = at, moistureSource = source)

    @Test
    fun `a good reading passes unchanged`() = runTest(UnconfinedTestDispatcher()) {
        val checked = resolver(farm()).check(AppMode.LIVE, raw(44f), now, now)
        assertEquals(raw(44f), checked.sensors)
        assertTrue(checked.problems.isEmpty())
    }

    @Test
    fun `an impossible value is replaced by the estimate and reported`() = runTest(UnconfinedTestDispatcher()) {
        val checked = resolver(farm()).check(AppMode.LIVE, raw(163f), now, now)
        assertEquals(listOf(SensorProblem(SensorKind.SOIL_MOISTURE, SensorFault.OUT_OF_RANGE)), checked.problems)
        assertEquals(MoistureSource.ESTIMATED, checked.sensors.moistureSource)
        assertTrue("${checked.sensors.soilMoisturePct}", checked.sensors.soilMoisturePct in 60f..99f)
    }

    @Test
    fun `without facts for an estimate there is no number at all`() = runTest(UnconfinedTestDispatcher()) {
        val checked = resolver(farm(), weather(past = emptyList())).check(AppMode.LIVE, raw(163f), now, now)
        assertEquals(MoistureSource.NONE, checked.sensors.moistureSource)
        assertEquals(null, checked.sensors.usableMoisturePct)
    }

    @Test
    fun `a farm that never had a sensor gets the estimate and no sensor problem`() = runTest(UnconfinedTestDispatcher()) {
        val checked = resolver(farm()).check(AppMode.LIVE, raw(0f, source = MoistureSource.NONE), now.minusSeconds(99_999), now)
        assertTrue(checked.problems.isEmpty())
        assertEquals(MoistureSource.ESTIMATED, checked.sensors.moistureSource)
    }

    @Test
    fun `a device that went silent is noticed, also after an app restart`() = runTest(UnconfinedTestDispatcher()) {
        resolver(farm()).check(AppMode.LIVE, raw(44f), now, now)
        val later = now.plus(3, ChronoUnit.HOURS)
        val offline = listOf(SensorProblem(SensorKind.DEVICE, SensorFault.OFFLINE_TOO_LONG))

        assertEquals(offline, resolver(farm()).check(AppMode.LIVE, raw(44f), now, later).problems)
        // After a restart only the saved estimate is left; it must not be taken for a measurement.
        val restored = resolver(farm()).check(AppMode.LIVE, raw(70f, source = MoistureSource.ESTIMATED), now, later)
        assertEquals(offline, restored.problems)
    }

    @Test
    fun `a jump is only seen with memory, and a new demo scenario forgets it`() = runTest(UnconfinedTestDispatcher()) {
        val r = resolver(farm())
        r.check(AppMode.MOCK, raw(60f, now), now, now)
        val t1 = now.plusSeconds(60)
        assertEquals(SensorFault.IMPOSSIBLE_JUMP, r.check(AppMode.MOCK, raw(12f, t1), t1, t1).problems.single().fault)

        val t2 = now.plusSeconds(120)
        r.restartMockSensor(from = t2)
        assertTrue(r.check(AppMode.MOCK, raw(12f, t2), t2, t2).problems.isEmpty())
    }

    @Test
    fun `a demo fault never touches the real sensor's memory`() = runTest(UnconfinedTestDispatcher()) {
        val farm = farm()
        resolver(farm).check(AppMode.MOCK, raw(60f), now, now)
        assertTrue(farm.sensorHealth.read().channels.isEmpty())
    }

    @Test
    fun `the farmer's watering completes the estimate, and demo waterings stay in the demo`() = runTest(UnconfinedTestDispatcher()) {
        val dry = weather(past = rainyPast.takeLast(10).map { it.copy(rainMm = 0f) })
        val farm = farm()
        val r = resolver(farm, dry)
        farm.waterings.update { listOf(WateringRecord(now.minus(2, ChronoUnit.DAYS).toEpochMilli(), demo = true)) }
        assertEquals(SoilWater.Missing(MissingFact.LAST_WATERING), r.estimateSoilWater(AppMode.LIVE, now))
        assertTrue(r.estimateSoilWater(AppMode.MOCK, now) is SoilWater.Estimated)
    }

    @Test
    fun `the decision carries an id and the cited fertilizer dose`() = runTest(UnconfinedTestDispatcher()) {
        val r = resolver(farm(), crop = "Soybean")
        val d = r.evaluate(raw(44f), null, null, null, true)
        assertEquals("d-${LocalDate.now().toString().replace("-", "")}-HealthyRange-LOW", d.decisionId)
        assertEquals(d.decisionId, r.evaluate(raw(45f), null, null, null, true).decisionId)
        assertTrue(d.fertilizerRecommendation is FertilizerRecommendation.General)
    }

    @Test
    fun `an old or missing forecast is not a promise of dry weather`() {
        assertEquals(RainOutlook.DRY, weather().toRainOutlook(now))
        assertEquals(RainOutlook.RAIN_EXPECTED_SOON, weather(rainChance = 60).toRainOutlook(now))
        assertEquals(RainOutlook.UNKNOWN, weather(status = DataSourceStatus.CACHED, fetchedAt = now.minus(25, ChronoUnit.HOURS)).toRainOutlook(now))
        assertEquals(RainOutlook.UNKNOWN, weather(status = DataSourceStatus.LOADING).toRainOutlook(now))
        assertTrue(weather(condition = WeatherCondition.STORM).stormExpected(now))
        assertTrue(!weather(condition = WeatherCondition.STORM, fetchedAt = now.minus(3, ChronoUnit.DAYS)).stormExpected(now))
    }
}
