package com.krishinirnay.pump

import com.google.firebase.database.ServerValue
import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.MockControls
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.pump.FirebasePump.Companion.statusOf
import com.krishinirnay.core.pump.FirebasePump.Companion.toFields
import com.krishinirnay.core.pump.MockPump
import com.krishinirnay.core.pump.PumpCommand
import com.krishinirnay.core.pump.PumpController
import com.krishinirnay.core.pump.PumpDevice
import com.krishinirnay.core.pump.PumpLink
import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpRules.MINUTE
import com.krishinirnay.core.pump.PumpStatus
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.pump.WaitReason
import com.krishinirnay.testutil.InMemoryDataStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpControllerTest {
    private val scope = CoroutineScope(UnconfinedTestDispatcher())
    private val mode = MutableStateFlow(AppMode.LIVE)
    private val settings = mockk<SettingsRepository> { every { appMode } returns mode }
    private val farm = FarmStores(InMemoryDataStore(), scope)
    private val field = MutableStateFlow(fieldWith(IrrigationAction.IRRIGATE))
    private val fieldRepo = mockk<FieldStateRepository> { every { fieldState } returns field }
    private val sky = MutableStateFlow(weather())
    private val weatherRepo = mockk<WeatherRepository> { every { weather } returns sky }
    private val now = System.currentTimeMillis()

    /** A device that obeys at once, unless it is told not to answer. */
    private class FakePump(now: Long) : PumpDevice {
        override val link = MutableStateFlow(PumpLink(PumpLinkState.READY, PumpStatus(lastSeen = now, hasPower = true)))
        val sent = mutableListOf<PumpCommand>()
        var reachable = true
        override suspend fun send(command: PumpCommand): Boolean {
            if (!reachable) return false
            sent += command
            val s = link.value.status
            val on = command.on ?: s.commandOn
            val t = s.lastSeen!!
            link.value = link.value.copy(
                status = s.copy(
                    commandOn = on, commandAt = if (command.on != null) t else s.commandAt, mode = command.mode ?: s.mode,
                    running = on && command.waitForPower != true, startedAt = if (on && !s.running) t else s.startedAt,
                    waitForPower = command.waitForPower ?: s.waitForPower, maxRunMinutes = command.maxRunMinutes ?: s.maxRunMinutes,
                ),
            )
            return true
        }
        fun at(time: Long, change: (PumpStatus) -> PumpStatus = { it }) {
            link.value = link.value.copy(status = change(link.value.status.copy(lastSeen = time)))
        }
    }

    private val live = FakePump(now)
    private val demo = FakePump(now)
    private val pump = PumpController(scope, settings, demo, live, fieldRepo, weatherRepo, farm)

    private fun fieldWith(action: IrrigationAction, source: MoistureSource = MoistureSource.SENSOR, online: Boolean = true) = FieldState(
        fieldId = "f", sensors = SensorReading(15f, null, null, timestamp = Instant.now(), moistureSource = source),
        deviceStatus = DeviceStatus(online, Instant.now()),
        decision = DecisionOutput(
            RiskLevel.HIGH, RiskLevel.HIGH, RiskLevel.UNKNOWN, RiskLevel.UNKNOWN, RecommendationOutcome.IrrigateSevere, 1f, emptyList(),
            irrigationAction = action, decisionId = "d-7",
        ),
        dataSource = AppMode.LIVE,
    )

    private fun weather(rain: Int = 0) = WeatherState(
        locationLabel = "", currentTempC = 30, condition = WeatherCondition.SUNNY, windKph = 5, humidityPct = 50, rainChancePct = rain,
        rainInHoursLabel = "24", daily = emptyList(), status = DataSourceStatus.LIVE, fetchedAt = Instant.now(),
    )

    @Test
    fun `auto runs from the engine's advice and the run becomes a watering`() = runTest {
        farm.settings.update { FarmSettings(flowLitresPerHour = 6_000f) }
        pump.setMode(PumpMode.AUTO)
        assertTrue(live.link.value.status.running)
        val run = farm.pumpRuns.read().single()
        assertTrue(run.auto)
        assertEquals("d-7", run.decisionId)

        // Half an hour later the soil is wet enough.
        live.at(now + 30 * MINUTE)
        field.value = field.value.copy(sensors = field.value.sensors.copy(soilMoisturePct = 45f))
        pump.check(now + 30 * MINUTE)
        assertFalse(live.link.value.status.commandOn)
        assertEquals(StopReason.SOIL_WET_ENOUGH, farm.pumpRuns.read().single().stopReason)
        val watering = farm.waterings.read().single()
        assertEquals(0.5f, watering.hours!!, 0.001f)
        assertEquals(3_000f, watering.litres!!, 1f)
        // AUTO is still on and now says what it waits for.
        assertEquals(PumpMode.AUTO, live.link.value.status.mode)
    }

    @Test
    fun `auto never acts on an estimate or an old reading`() = runTest {
        listOf(fieldWith(IrrigationAction.IRRIGATE, MoistureSource.ESTIMATED), fieldWith(IrrigationAction.IRRIGATE, online = false)).forEach {
            field.value = it
            pump.setMode(PumpMode.AUTO)
            assertFalse(live.link.value.status.commandOn)
            assertEquals(WaitReason.MOISTURE_NOT_MEASURED, pump.view.first().waiting)
        }
    }

    @Test
    fun `rain soon holds auto back but not the farmer`() = runTest {
        sky.value = weather(rain = 80)
        pump.setMode(PumpMode.AUTO)
        assertFalse(live.link.value.status.commandOn)
        assertEquals(WaitReason.RAIN_SOON, pump.view.first().waiting)

        assertTrue(pump.turnOn())
        assertTrue(live.link.value.status.running)
        assertEquals(PumpMode.MANUAL, live.link.value.status.mode)
    }

    @Test
    fun `off by the farmer also leaves auto`() = runTest {
        pump.setMode(PumpMode.AUTO)
        assertTrue(pump.turnOff())
        assertEquals(PumpMode.MANUAL, live.link.value.status.mode)
        assertFalse(live.link.value.status.commandOn)
        assertEquals(StopReason.FARMER, farm.pumpRuns.read().single().stopReason)
    }

    @Test
    fun `a command that does not arrive is reported and not remembered`() = runTest {
        live.reachable = false
        assertFalse(pump.turnOn())
        assertTrue(farm.pumpRuns.read().isEmpty())
    }

    @Test
    fun `mock mode only ever touches the demo pump`() = runTest {
        mode.value = AppMode.MOCK
        pump.turnOn()
        assertTrue(demo.link.value.status.running)
        assertTrue(live.sent.isEmpty())
        assertTrue(farm.pumpRuns.read().single().demo)
    }

    @Test
    fun `the demo pump waters the demo field, stops after the longest run and starts when power returns`() = runTest {
        // Live Mode here, so the pump's own clock does not run: the test moves the time.
        val mockField = mockk<FieldStateRepository>(moreInterfaces = arrayOf(MockControls::class), relaxed = true)
        val mockPump = MockPump(scope, settings, mockField)
        mockPump.send(PumpCommand(on = true))
        assertTrue(mockPump.link.value.status.running)
        verify { (mockField as MockControls).pumpWaters(true) }

        mockPump.tick(System.currentTimeMillis() + 61 * MINUTE)
        assertFalse(mockPump.link.value.status.running)
        assertEquals(StopReason.MAX_TIME, mockPump.link.value.status.deviceStopReason)
        // The old command must not start it again.
        mockPump.tick(System.currentTimeMillis() + 62 * MINUTE)
        assertFalse(mockPump.link.value.status.running)

        mockPump.setPower(false)
        mockPump.send(PumpCommand(on = true, waitForPower = true))
        assertFalse(mockPump.link.value.status.running)
        mockPump.setPower(true)
        mockPump.tick(System.currentTimeMillis())
        assertTrue(mockPump.link.value.status.running)
        assertFalse(mockPump.link.value.status.waitForPower)
    }

    @Test
    fun `the database node is read safely`() {
        assertEquals(PumpStatus(), statusOf(null, 0))
        val node = mapOf(
            "command" to "ON", "commandAt" to 10_000L, "mode" to "AUTO", "maxRunMinutes" to 30L, "state" to "ON",
            "startedAt" to 11_000L, "lastSeen" to 12_000L, "power" to true, "stopReason" to "NO_POWER",
        )
        val expected = PumpStatus(
            commandOn = true, commandAt = 9_000, mode = PumpMode.AUTO, maxRunMinutes = 30, running = true, startedAt = 10_000,
            lastSeen = 11_000, hasPower = true, deviceStopReason = StopReason.NO_POWER,
        )
        assertEquals(expected, statusOf(node, offset = 1_000)) // the server's clock is one second ahead of the phone
        val odd = statusOf(mapOf("command" to 1L, "mode" to "TURBO", "maxRunMinutes" to 99_999L, "power" to "yes", "stopReason" to "?"), 0)
        assertEquals(PumpStatus(maxRunMinutes = 240), odd)
    }

    @Test
    fun `only what changes is written`() {
        assertEquals(mapOf("command" to "OFF", "commandAt" to ServerValue.TIMESTAMP, "waitForPower" to false), PumpCommand(on = false, waitForPower = false).toFields())
        assertEquals(mapOf("mode" to "AUTO"), PumpCommand(mode = PumpMode.AUTO).toFields())
        assertNull(PumpCommand(maxRunMinutes = 15).toFields()["command"])
    }
}
