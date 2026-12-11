package com.krishinirnay.pump

import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.network.IrrigationApiService
import com.krishinirnay.core.network.dto.IrrigationCommandDto
import com.krishinirnay.core.network.dto.IrrigationCommandRequestDto
import com.krishinirnay.core.network.dto.IrrigationDeviceDto
import com.krishinirnay.core.network.dto.IrrigationStateDto
import com.krishinirnay.core.pump.PumpCommand
import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpRules
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.pump.WifiPump
import com.krishinirnay.testutil.InMemoryDataStore
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class WifiPumpTest {
    /** Behaves like the sketch: AUTO on the board refuses ON by hand, and OFF always works. */
    private class FakeBoard : IrrigationApiService {
        var device = IrrigationDeviceDto(
            online = true, last_seen_s = 0.0, mode = "MANUAL", pump_on = false,
            dry_threshold = 35.0, target_threshold = 45.0, max_runtime_s = 10, cooldown_s = 60,
        )
        var gone = false
        /** The laptop way: a command is confirmed only on the next look. */
        var slow = false
        val sent = mutableListOf<IrrigationCommandRequestDto>()
        private var command: IrrigationCommandDto? = null

        override suspend fun getState(): IrrigationStateDto {
            if (gone) throw IOException("gone")
            return IrrigationStateDto(device, command)
        }

        override suspend fun sendCommand(request: IrrigationCommandRequestDto): Response<IrrigationCommandDto> {
            if (gone) throw IOException("gone")
            sent += request
            var result = "ok"
            when (request.action) {
                "pump_on" -> if (device.mode == "AUTO") result = "rejected: switch to MANUAL first" else device = device.copy(pump_on = true)
                "pump_off" -> device = device.copy(pump_on = false, last_stop_reason = "turned off manually")
                "set_mode" -> device = device.copy(mode = request.mode!!)
                "set_config" -> device = device.copy(max_runtime_s = request.max_runtime_s!!)
            }
            val done = IrrigationCommandDto("${sent.size}", request.action, if (result == "ok") "acked" else "rejected", result)
            command = done
            return Response.success(202, if (slow) done.copy(state = "pending", result = null) else done)
        }
    }

    private val farm = FarmStores(InMemoryDataStore(), CoroutineScope(UnconfinedTestDispatcher()))
    private val board = FakeBoard()
    private val pump = WifiPump(board, farm)

    @Test
    fun `nothing is shown as connected until a board has answered`() = runTest {
        board.gone = true
        pump.refresh()
        assertEquals(PumpLinkState.NOT_SET_UP, pump.link.value.state)
        board.gone = false
        pump.refresh()
        assertEquals(PumpLinkState.READY, pump.link.value.state)
        assertFalse(pump.link.value.status.running)
    }

    @Test
    fun `on and off by hand, directly and through the laptop`() = runTest {
        for (slow in listOf(false, true)) {
            board.slow = slow
            pump.refresh()
            assertTrue(pump.send(PumpCommand(on = true, mode = PumpMode.MANUAL, waitForPower = false)))
            assertTrue(pump.link.value.status.running)
            assertTrue(pump.send(PumpCommand(on = false, mode = PumpMode.MANUAL, waitForPower = false)))
            assertFalse(pump.link.value.status.running)
            assertEquals(StopReason.FARMER, pump.link.value.status.deviceStopReason)
        }
    }

    @Test
    fun `AUTO stays with the decision in the app, the board is put in MANUAL`() = runTest {
        board.device = board.device.copy(mode = "AUTO")
        pump.refresh()
        assertEquals(PumpMode.AUTO, pump.link.value.status.mode)

        assertTrue(pump.send(PumpCommand(mode = PumpMode.AUTO)))
        assertEquals("MANUAL", board.device.mode)
        assertEquals(PumpMode.AUTO, pump.link.value.status.mode)
        assertTrue("the rules of the app may start it now", pump.send(PumpCommand(on = true, waitForPower = false)))
        assertTrue(board.device.pump_on)

        assertTrue(pump.send(PumpCommand(on = false, mode = PumpMode.MANUAL)))
        assertEquals(PumpMode.MANUAL, pump.link.value.status.mode)
    }

    @Test
    fun `while the board runs its own AUTO the app does not press ON as well`() = runTest {
        board.device = board.device.copy(mode = "AUTO")
        pump.refresh()
        assertTrue(pump.send(PumpCommand(on = true, waitForPower = false)))
        assertTrue(board.sent.isEmpty())
    }

    @Test
    fun `a board that stops answering becomes silent, a command to it fails and is not kept`() = runTest {
        pump.refresh()
        board.gone = true
        assertFalse(pump.send(PumpCommand(on = true, mode = PumpMode.MANUAL)))
        board.gone = false
        pump.refresh()
        assertFalse(pump.link.value.status.running)
        board.device = board.device.copy(online = false, last_seen_s = 600.0)
        pump.refresh()
        assertTrue(PumpRules.isSilent(pump.link.value.status, System.currentTimeMillis()))
    }

    @Test
    fun `a board on the same Wi-Fi counts as gone seconds after its power is cut, not minutes`() = runTest {
        pump.refresh()
        val status = pump.link.value.status
        assertFalse(PumpRules.isSilent(status, status.lastSeen!! + 10_000))
        assertTrue(PumpRules.isSilent(status, status.lastSeen!! + 25_000))
    }

    @Test
    fun `longest run goes to the board in seconds and keeps its other settings`() = runTest {
        pump.refresh()
        assertEquals("10 seconds are shown as at most one minute", 1, pump.link.value.status.maxRunMinutes)
        assertTrue(pump.send(PumpCommand(maxRunMinutes = 60)))
        assertEquals(IrrigationCommandRequestDto("set_config", null, 35.0, 45.0, 3600, 60), board.sent.single())
        assertEquals(60, pump.link.value.status.maxRunMinutes)
    }

    @Test
    fun `waiting for power is refused, the board cannot see power`() = runTest {
        pump.refresh()
        assertFalse(pump.send(PumpCommand(on = true, mode = PumpMode.MANUAL, waitForPower = true)))
        assertTrue(board.sent.isEmpty())
    }

    @Test
    fun `the board's stop reasons`() {
        assertEquals(StopReason.MAX_TIME, WifiPump.stopReasonOf("max runtime reached"))
        assertEquals(StopReason.SOIL_WET_ENOUGH, WifiPump.stopReasonOf("target moisture reached"))
        assertEquals(StopReason.FARMER, WifiPump.stopReasonOf("emergency stop"))
        assertEquals(StopReason.DEVICE_STOPPED, WifiPump.stopReasonOf("sensor fault"))
        assertNull(WifiPump.stopReasonOf(null))
    }
}
