package com.krishinirnay.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.krishinirnay.core.data.local.FieldStateCache
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.decision.RecommendationOutcome
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Regression test: the Mock engine ticks (and saves) even while Live Mode is
 * active. Live Mode must never restore those simulated readings as if they
 * were real sensor data.
 */
class FieldStateCacheTest {

    private val dataStore = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(UnconfinedTestDispatcher()),
        produceFile = { File(createTempDir(), "test_cache.preferences_pb") },
    )
    private val cache = FieldStateCache(dataStore)

    private fun state(source: AppMode, moisture: Float) = FieldState(
        fieldId = "field",
        sensors = SensorReading(soilMoisturePct = moisture, temperatureC = null, humidityPct = null, timestamp = Instant.EPOCH),
        deviceStatus = DeviceStatus(isOnline = true, lastSeenAt = Instant.EPOCH),
        decision = DecisionOutput(
            overallRisk = RiskLevel.LOW, waterStressRisk = RiskLevel.LOW, heatRisk = RiskLevel.UNKNOWN,
            cropHealthRisk = RiskLevel.UNKNOWN, recommendation = RecommendationOutcome.NotEnoughData,
            confidence = 1f, reasons = emptyList(),
        ),
        dataSource = source,
    )

    @Test
    fun `a simulated reading is never restored as a live one`() = runTest(UnconfinedTestDispatcher()) {
        cache.save(state(AppMode.MOCK, moisture = 61f))

        assertNull(cache.load(AppMode.LIVE))
    }

    @Test
    fun `each mode gets back its own last reading`() = runTest(UnconfinedTestDispatcher()) {
        cache.save(state(AppMode.LIVE, moisture = 12f))
        cache.save(state(AppMode.MOCK, moisture = 61f))

        assertEquals(12f, cache.load(AppMode.LIVE)!!.sensors.soilMoisturePct)
        assertEquals(61f, cache.load(AppMode.MOCK)!!.sensors.soilMoisturePct)
    }

    @Test
    fun `a mock reading left in the live slot by an older version is ignored`() = runTest(UnconfinedTestDispatcher()) {
        cache.save(state(AppMode.MOCK, moisture = 61f))
        val mockJson = dataStore.data.first()[stringPreferencesKey("cached_mock_field_state")]!!
        dataStore.edit { it[stringPreferencesKey("cached_field_state")] = mockJson }

        assertNull(cache.load(AppMode.LIVE))
    }
}
