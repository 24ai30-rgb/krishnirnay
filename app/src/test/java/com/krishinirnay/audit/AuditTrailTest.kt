package com.krishinirnay.audit

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.krishinirnay.core.audit.AuditEvent
import com.krishinirnay.core.audit.AuditEventType
import com.krishinirnay.core.audit.AuditExporter
import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.audit.AuditMapper.toAudit
import com.krishinirnay.core.audit.AuditMapper.toOutcome
import com.krishinirnay.core.audit.AuditRepositoryImpl
import com.krishinirnay.core.audit.AuditRetention
import com.krishinirnay.core.audit.AuditStore
import com.krishinirnay.core.audit.DataQualityWarning
import com.krishinirnay.core.audit.DecisionDiff
import com.krishinirnay.core.audit.decisionKey
import com.krishinirnay.core.data.local.FeedbackRepositoryImpl
import com.krishinirnay.core.data.local.FeedbackStore
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.model.SyncStatus
import com.krishinirnay.core.decision.DecisionEngine
import com.krishinirnay.core.decision.DecisionInput
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.ReasonOutcome
import com.krishinirnay.core.decision.region.DefaultRuleSet
import com.krishinirnay.core.simulation.ScenarioAction
import com.krishinirnay.core.simulation.ScenarioBaseline
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioSimulator
import com.krishinirnay.feature.audit.AuditDateFilter
import com.krishinirnay.feature.audit.AuditTypeFilter
import com.krishinirnay.feature.audit.filterAuditEvents
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val NOW: Instant = Instant.parse("2026-10-12T10:00:00Z")

private fun sensors(moisture: Float = 15f, temp: Float = 30f, at: Instant = NOW) =
    SensorReading(moisture, temp, 60f, nitrogenPpm = 12f, timestamp = at)

private fun fieldState(
    sensors: SensorReading = sensors(),
    disease: DiseaseResult? = null,
    online: Boolean = true,
): FieldState {
    val decision = DecisionEngine.evaluate(
        DecisionInput(sensors, null, disease, online, rainOutlook = RainOutlook.DRY, cropStage = "Flowering"),
        DefaultRuleSet,
    )
    return FieldState("field-1", sensors, DeviceStatus(online, sensors.timestamp), decision, disease, null, emptyList(), AppMode.LIVE)
}

private val liveSync = SyncStatus(isOnline = true, lastSyncedAt = NOW, source = AppMode.LIVE)

private fun fieldEvent(id: String = "e1", state: FieldState = fieldState(), sync: SyncStatus = liveSync, now: Instant = NOW) =
    AuditMapper.fieldDecision(id, now, state, sync, "Cotton", "Flowering", null, RainOutlook.DRY)

private fun simEvent(id: String, baselineEventId: String?): AuditEvent {
    val state = fieldState()
    val b = ScenarioBaseline(state.sensors, RainOutlook.DRY, "Flowering", null, null, true, true)
    val wait = ScenarioSimulator.simulate(b, b.toInputs().copy(soilMoisturePct = 80f), ScenarioAction.WAIT)!!
    val irrigate = ScenarioSimulator.simulate(b, b.toInputs(), ScenarioAction.IRRIGATE_NOW)!!
    return AuditMapper.simulation(
        id, NOW, "field-1", DataSourceStatus.LIVE, "Cotton", b, state.decision, baselineEventId,
        ScenarioPreset.CUSTOM, wait, listOf(irrigate), null,
    )
}

class AuditMapperTest {

    @Test
    fun `a field decision keeps the exact inputs, engine output, rules and version`() {
        val disease = DiseaseResult("blight", "Early blight", 0.87f, RiskLevel.MEDIUM, "disease-v3", NOW.minusSeconds(60))
        val state = fieldState(disease = disease)
        val e = fieldEvent(state = state)

        assertEquals(AuditEventType.FIELD_DECISION, e.eventType)
        assertFalse(e.isSimulation)
        assertEquals(15f, e.inputs.soilMoisturePct, 0f)
        assertEquals(12f, e.inputs.nitrogenPpm!!, 0f)
        assertEquals("LIVE", e.dataSource)
        assertEquals("Flowering", e.cropStage)
        assertEquals(state.decision.recommendation.toString(), e.decision.recommendation)
        assertEquals("HIGH", e.decision.overallRisk)
        assertTrue("WATER_STRESS_FROM_MOISTURE_HIGH" in e.decision.triggeredRules)
        assertEquals("rules-v2", e.decision.engineVersion)
        assertEquals("General/General", e.decision.ruleSetLabel)
        // The scan's own confidence and model version are copied, never recomputed or invented.
        assertEquals(0.87f, e.modelOutputs.disease!!.confidence, 0f)
        assertEquals("disease-v3", e.modelOutputs.disease!!.modelVersion)
        assertNull(e.modelOutputs.pest)
        assertNull(e.simulation)
    }

    @Test
    fun `data quality flags stale cached offline and missing information`() {
        val old = sensors(at = NOW.minus(Duration.ofHours(3)))
        val e = fieldEvent(
            state = fieldState(sensors = old, online = false),
            sync = SyncStatus(isOnline = false, lastSyncedAt = old.timestamp, source = AppMode.LIVE),
        )
        assertEquals("CACHED", e.dataSource)
        assertTrue(DataQualityWarning.SENSOR_NOT_LIVE.name in e.dataQuality)
        assertTrue(DataQualityWarning.SENSOR_STALE.name in e.dataQuality)
        assertTrue(DataQualityWarning.DEVICE_OFFLINE.name in e.dataQuality)
        assertTrue(DataQualityWarning.NO_DISEASE_SCAN.name in e.dataQuality)

        val demo = fieldEvent(sync = SyncStatus(true, NOW, AppMode.MOCK))
        assertEquals("MOCK", demo.dataSource)
        assertTrue(DataQualityWarning.DEMO_DATA.name in demo.dataQuality)
    }

    @Test
    fun `a simulation is marked as such and carries baseline inputs and the real baseline decision`() {
        val real = fieldEvent("real-1")
        val sim = simEvent("sim-1", baselineEventId = real.eventId)

        assertEquals(AuditEventType.SIMULATION, sim.eventType)
        assertTrue(sim.isSimulation)
        assertNull(sim.inputs.sensorTimestampMillis) // simulated inputs are never presented as a sensor reading
        val s = sim.simulation!!
        assertEquals(AuditMapperConstants.RULE_BASED, s.resultKind)
        assertEquals(15f, s.baselineInputs.soilMoisturePct, 0f)
        assertEquals(80f, sim.inputs.soilMoisturePct, 0f)
        assertEquals(real.decision.recommendation, s.baselineDecision.recommendation)
        assertEquals("real-1", s.baselineEventId)
        assertEquals(listOf("IRRIGATE_NOW"), s.alternatives.map { it.action })
        assertTrue("IRRIGATION_EFFECT_ASSUMED" in s.caveats)
        assertNotEquals(real.decision.overallRisk, sim.decision.overallRisk) // 15% -> 80% moisture really changes the result
    }

    @Test
    fun `reasons round-trip back to the structured outcomes the UI localises`() {
        val reasons = fieldEvent().decision.reasons.mapNotNull { it.toOutcome() }
        assertTrue(reasons.any { it is ReasonOutcome.SoilMoisture && it.pct == 15f && it.risk == RiskLevel.HIGH })
        assertEquals(fieldState().decision.reasons, reasons)
        assertEquals(fieldState().decision.recommendation, AuditMapper.recommendationOf(fieldEvent().decision.recommendation))
    }

    @Test
    fun `diff explains why a scenario differs from the real decision`() {
        val real = fieldEvent().decision
        val wet = simEvent("s", null).decision
        val diff = DecisionDiff.between(real, wet)
        assertFalse(diff.isEmpty)
        assertTrue(diff.riskChanges.any { it.from == "HIGH" })
        assertTrue(diff.recommendationChanged)
        assertTrue("WATER_STRESS_FROM_MOISTURE_HIGH" in diff.rulesRemoved)
        assertTrue(DecisionDiff.between(real, real).isEmpty)
    }

    @Test
    fun `same outcome gives the same key so ticks are not recorded twice`() {
        assertEquals(fieldEvent("a").decisionKey(), fieldEvent("b").decisionKey())
        assertNotEquals(fieldEvent("a").decisionKey(), fieldEvent("b", fieldState(sensors(moisture = 70f))).decisionKey())
    }

    @Test
    fun `export keeps simulations labelled and marks farmer outcomes as unverified`() {
        val real = fieldEvent("real-1")
        val sim = simEvent("sim-1", "real-1")
        val fb = FeedbackEntry("f1", NOW, "Cotton", null, real.decision.recommendation, FeedbackAction.YES, FeedbackResult.CROP_IMPROVED, "ok", "real-1")
        val json = AuditExporter.toJson(listOf(real, sim), listOf(fb), NOW)
        assertTrue(json.contains("\"eventType\": \"SIMULATION\""))
        assertTrue(json.contains("FARMER_REPORTED_UNVERIFIED"))
        assertFalse(json.contains("password", ignoreCase = true))
    }

    @Test
    fun `filters separate actual from simulated and bound by date`() {
        val old = fieldEvent("old", now = NOW.minus(Duration.ofDays(10)))
        val events = listOf(simEvent("s", null), fieldEvent("new"), old)
        assertEquals(listOf("s"), filterAuditEvents(events, AuditTypeFilter.SIMULATED, AuditDateFilter.ANY, NOW).map { it.eventId })
        assertEquals(listOf("new", "old"), filterAuditEvents(events, AuditTypeFilter.ACTUAL, AuditDateFilter.ANY, NOW).map { it.eventId })
        assertEquals(listOf("s", "new"), filterAuditEvents(events, AuditTypeFilter.ALL, AuditDateFilter.LAST_WEEK, NOW).map { it.eventId })
    }

    @Test
    fun `retention keeps a bounded history and simulations never push out real decisions`() {
        val decisions = (1..AuditRetention.MAX_FIELD_DECISIONS).map { fieldEvent("d$it") }
        val sims = (1..AuditRetention.MAX_SIMULATIONS + 20).map { simEvent("s$it", null) }
        val trimmed = AuditRetention.trim(sims + decisions)
        assertEquals(AuditRetention.MAX_FIELD_DECISIONS, trimmed.count { !it.isSimulation })
        assertEquals(AuditRetention.MAX_SIMULATIONS, trimmed.count { it.isSimulation })
    }
}

private object AuditMapperConstants {
    const val RULE_BASED = com.krishinirnay.core.audit.AuditSimulation.RESULT_KIND_RULE_BASED
}

class AuditRepositoryTest {

    private fun tempFile(): File = File.createTempFile("audit_test", "").let { it.delete(); it.mkdirs(); File(it, "audit.preferences_pb") }

    private fun realStore(file: File = tempFile()) = AuditStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher()), produceFile = { file }),
    )

    @Test
    fun `records persist locally and survive a restart with no network involved`() = runTest(UnconfinedTestDispatcher()) {
        val store = realStore()
        val repo = AuditRepositoryImpl(backgroundScope, store)
        assertTrue(repo.record(fieldEvent("e1")).isSuccess)
        assertTrue(repo.record(simEvent("s1", "e1")).isSuccess)

        val restarted = AuditRepositoryImpl(backgroundScope, store)
        assertTrue(restarted.isLoaded.value)
        assertEquals(setOf("e1", "s1"), restarted.events.value.map { it.eventId }.toSet())
        assertEquals(AuditEventType.FIELD_DECISION, restarted.events.value.first { it.eventId == "e1" }.eventType)
        assertEquals(AuditEventType.SIMULATION, restarted.events.value.first { it.eventId == "s1" }.eventType)
        assertEquals("e1", restarted.events.value.first { it.eventId == "s1" }.simulation!!.baselineEventId)
    }

    @Test
    fun `a simulation cannot overwrite an actual decision and ids stay distinct`() = runTest(UnconfinedTestDispatcher()) {
        val repo = AuditRepositoryImpl(backgroundScope, realStore())
        val real = fieldEvent("e1")
        repo.record(real)
        repo.record(simEvent("s1", "e1"))

        val stored = repo.events.value.first { it.eventId == "e1" }
        assertEquals(real, stored)
        assertEquals(2, repo.events.value.size)
    }

    @Test
    fun `the snapshot is not rewritten when the same decision is later followed up`() = runTest(UnconfinedTestDispatcher()) {
        val repo = AuditRepositoryImpl(backgroundScope, realStore())
        val real = fieldEvent("e1")
        repo.record(real)

        val feedback = FeedbackRepositoryImpl(
            backgroundScope,
            FeedbackStore(PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher()), produceFile = { tempFile() })),
        )
        feedback.record(FeedbackEntry("f1", NOW, "Cotton", null, real.decision.recommendation, FeedbackAction.YES, FeedbackResult.CROP_IMPROVED, null, "e1"))
        feedback.record(FeedbackEntry("f2", NOW, "Cotton", null, "HealthyRange", FeedbackAction.NO, null, null, "other"))

        assertEquals(real, repo.events.value.single())
        assertEquals(listOf("f1"), feedback.entries.value.filter { it.auditEventId == "e1" }.map { it.id })
    }

    @Test
    fun `a failing database reports failure and does not pretend the record was saved`() = runTest(UnconfinedTestDispatcher()) {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flowOf(emptyPreferences())
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("disk full")
        }
        val repo = AuditRepositoryImpl(backgroundScope, AuditStore(broken))

        val result = repo.record(fieldEvent("e1"))

        assertTrue(result.isFailure)
        assertTrue(repo.events.value.isEmpty())
    }

    @Test
    fun `one unreadable record is skipped without losing the rest`() = runTest(UnconfinedTestDispatcher()) {
        val file = tempFile()
        val ds = PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher()), produceFile = { file })
        val store = AuditStore(ds)
        store.save(listOf(fieldEvent("good")))
        val key = stringPreferencesKey("audit_events_v1")
        ds.edit { it[key] = it[key]!!.removeSuffix("]") + ",{\"eventId\":\"broken\"}]" }

        val loaded = store.load()
        assertEquals(listOf("good"), loaded.map { it.eventId })
        assertNotNull(loaded.single().decision)
    }

    @Test
    fun `old records without newer optional fields still decode`() = runTest(UnconfinedTestDispatcher()) {
        val ds = PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher()), produceFile = { tempFile() })
        val minimal = """[{"eventId":"v1","createdAtMillis":1,"eventType":"FIELD_DECISION","fieldId":"f","dataSource":"LIVE",
            "inputs":{"soilMoisturePct":1,"temperatureC":2,"humidityPct":3,"rainOutlook":"DRY","futureField":true},
            "decision":{"overallRisk":"LOW","waterStressRisk":"LOW","heatRisk":"LOW","cropHealthRisk":"UNKNOWN","pestRisk":"UNKNOWN",
            "recommendation":"HealthyRange","timing":"NoActionNeeded","expectedBenefit":"Unknown"}}]"""
        ds.edit { it[stringPreferencesKey("audit_events_v1")] = minimal }

        val e = AuditStore(ds).load().single()
        assertEquals(AuditEvent.SCHEMA_VERSION, e.schemaVersion)
        assertTrue(e.decision.triggeredRules.isEmpty())
    }
}
