package com.krishinirnay.feature.irrigation

import com.krishinirnay.core.network.dto.IrrigationDeviceDto
import com.krishinirnay.core.network.dto.IrrigationStateDto
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class IrrigationViewModelTest {

    private fun device(online: Boolean = true, mode: String = "MANUAL") = IrrigationDeviceDto(
        online = online, last_seen_s = 0.5, mode = mode, pump_on = false,
        dry_threshold = 35.0, target_threshold = 55.0, max_runtime_s = 10, cooldown_s = 60,
    )

    private fun ui(device: IrrigationDeviceDto?, sending: Boolean = false) =
        IrrigationUiState(loading = false, state = IrrigationStateDto(device = device), sending = sending)

    @Test
    fun `manual pump buttons only work on a live ESP32 in MANUAL mode`() {
        assertTrue(ui(device()).manualControlsEnabled)
        assertFalse(ui(device(mode = "AUTO")).manualControlsEnabled)
        assertFalse(ui(device(online = false)).manualControlsEnabled)
        assertFalse(ui(null).manualControlsEnabled)
        assertFalse(ui(device(), sending = true).manualControlsEnabled)
    }

    @Test
    fun `settings are checked against the same limits the ESP32 enforces`() {
        assertNull(validateSettings("35", "55", "10", "60"))
        assertEquals("Enter a number in every settings box.", validateSettings("35", "", "10", "60"))
        assertEquals("\"Start watering below\" must be lower than \"Stop watering at\".", validateSettings("55", "35", "10", "60"))
        assertEquals("Moisture levels must be between 0 and 100%.", validateSettings("35", "120", "10", "60"))
        assertEquals("Max pump run time must be 1 to 600 seconds.", validateSettings("35", "55", "0", "60"))
        assertEquals("Cooldown must be 0 to 3600 seconds.", validateSettings("35", "55", "10", "-1"))
    }

    @Test
    fun `the server's own explanation is shown when a command is refused`() {
        val offline = Response.error<Unit>(
            503,
            """{"detail":{"error":"esp32_offline","message":"ESP32 is offline, so the command was not sent."}}"""
                .toResponseBody("application/json".toMediaType()),
        )
        val validation = Response.error<Unit>(422, """{"detail":[{"msg":"bad"}]}""".toResponseBody("application/json".toMediaType()))

        assertEquals("ESP32 is offline, so the command was not sent.", offline.serverMessage(Json))
        assertEquals("The server refused the command (HTTP 422).", validation.serverMessage(Json))
    }
}
