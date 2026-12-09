package com.krishinirnay.feature.irrigation

import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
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
        assertEquals(SettingsProblem.MISSING, validateSettings("35", "", "10", "60"))
        assertEquals(SettingsProblem.ORDER, validateSettings("55", "35", "10", "60"))
        assertEquals(SettingsProblem.PERCENT_RANGE, validateSettings("35", "120", "10", "60"))
        assertEquals(SettingsProblem.RUNTIME_RANGE, validateSettings("35", "55", "0", "60"))
        assertEquals(SettingsProblem.COOLDOWN_RANGE, validateSettings("35", "55", "10", "-1"))
    }

    @Test
    fun `an offline ESP32 gets its own translated message, other refusals keep the server's text`() {
        val offline = Response.error<Unit>(
            503,
            """{"detail":{"error":"esp32_offline","message":"ESP32 is offline, so the command was not sent."}}"""
                .toResponseBody("application/json".toMediaType()),
        )
        val validation = Response.error<Unit>(422, """{"detail":[{"msg":"bad"}]}""".toResponseBody("application/json".toMediaType()))

        assertEquals(IrrigationError.Esp32Offline, offline.toIrrigationError(Json))
        assertEquals(IrrigationError.Server(message = null, httpCode = 422), validation.toIrrigationError(Json))
    }

    @Test
    fun `every pump-screen text exists in English, Hindi and Marathi and their placeholders match`() {
        val placeholders = Regex("%(\\.\\d+)?[sdf]")
        val fields = EnglishStrings::class.java.declaredFields.filter { it.name.startsWith("irrigation") }.onEach { it.isAccessible = true }
        assertTrue(fields.size > 50)
        for (field in fields) {
            val en = field.get(EnglishStrings) as String
            for (other in listOf(HindiStrings, MarathiStrings)) {
                val text = field.get(other) as String
                assertTrue("${field.name} is missing a translation", text.isNotBlank())
                assertEquals("${field.name}: placeholders differ", placeholders.findAll(en).map { it.value }.toList(), placeholders.findAll(text).map { it.value }.toList())
            }
        }
    }
}
