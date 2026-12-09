package com.krishinirnay.feature.irrigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.network.IrrigationApiService
import com.krishinirnay.core.network.dto.IrrigationCommandRequestDto
import com.krishinirnay.core.network.dto.IrrigationDeviceDto
import com.krishinirnay.core.network.dto.IrrigationStateDto
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.Response

private const val POLL_INTERVAL_MS = 1_500L
private const val SERVER_UNREACHABLE =
    "Can't reach the KrishiNirnay server. Check that the backend is running on the laptop and this phone is connected to it."

data class IrrigationUiState(
    val loading: Boolean = true,
    val state: IrrigationStateDto? = null,
    val serverError: String? = null,
    val sending: Boolean = false,
    val commandError: String? = null,
) {
    val device: IrrigationDeviceDto? get() = state?.device
    val online: Boolean get() = device?.online == true

    /** Manual ON/OFF only on a live ESP32 in MANUAL mode. Emergency STOP is never gated (see screen). */
    val manualControlsEnabled: Boolean get() = online && device?.mode == "MANUAL" && !sending
    val settingsEnabled: Boolean get() = online && !sending
}

/**
 * Pump control. Every value shown is what the ESP32 itself last reported —
 * a button press only queues a command; the screen changes when the ESP32
 * confirms it, never optimistically.
 */
@HiltViewModel
class IrrigationViewModel @Inject constructor(
    private val api: IrrigationApiService,
    private val json: Json,
) : ViewModel() {

    private val _uiState = MutableStateFlow(IrrigationUiState())
    val uiState: StateFlow<IrrigationUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun pumpOn() = send(IrrigationCommandRequestDto(action = "pump_on"))

    fun pumpOff() = send(IrrigationCommandRequestDto(action = "pump_off"))

    fun emergencyStop() = send(IrrigationCommandRequestDto(action = "stop"))

    fun setAutoMode(enabled: Boolean) =
        send(IrrigationCommandRequestDto(action = "set_mode", mode = if (enabled) "AUTO" else "MANUAL"))

    fun calibrateDry() = send(IrrigationCommandRequestDto(action = "calibrate_dry"))

    fun calibrateWet() = send(IrrigationCommandRequestDto(action = "calibrate_wet"))

    fun saveSettings(dry: String, target: String, maxRuntime: String, cooldown: String) {
        val error = validateSettings(dry, target, maxRuntime, cooldown)
        if (error != null) {
            _uiState.update { it.copy(commandError = error) }
            return
        }
        send(
            IrrigationCommandRequestDto(
                action = "set_config",
                dry_threshold = dry.toDouble(),
                target_threshold = target.toDouble(),
                max_runtime_s = maxRuntime.toInt(),
                cooldown_s = cooldown.toInt(),
            ),
        )
    }

    private suspend fun refresh() {
        runCatching { api.getState() }
            .onSuccess { state -> _uiState.update { it.copy(loading = false, state = state, serverError = null) } }
            .onFailure { _uiState.update { it.copy(loading = false, serverError = SERVER_UNREACHABLE) } }
    }

    private fun send(request: IrrigationCommandRequestDto) {
        viewModelScope.launch {
            _uiState.update { it.copy(sending = true, commandError = null) }
            val error = runCatching { api.sendCommand(request) }.fold(
                onSuccess = { response -> if (response.isSuccessful) null else response.serverMessage(json) },
                onFailure = { SERVER_UNREACHABLE },
            )
            _uiState.update { it.copy(sending = false, commandError = error) }
            refresh()
        }
    }
}

/** Same limits the ESP32 enforces; checked here only to give a clear message before sending. */
internal fun validateSettings(dry: String, target: String, maxRuntime: String, cooldown: String): String? {
    val dryPct = dry.toDoubleOrNull()
    val targetPct = target.toDoubleOrNull()
    val runtime = maxRuntime.toIntOrNull()
    val cooldownS = cooldown.toIntOrNull()
    if (dryPct == null || targetPct == null || runtime == null || cooldownS == null) {
        return "Enter a number in every settings box."
    }
    return when {
        dryPct !in 0.0..100.0 || targetPct !in 0.0..100.0 -> "Moisture levels must be between 0 and 100%."
        dryPct >= targetPct -> "\"Start watering below\" must be lower than \"Stop watering at\"."
        runtime !in 1..600 -> "Max pump run time must be 1 to 600 seconds."
        cooldownS !in 0..3600 -> "Cooldown must be 0 to 3600 seconds."
        else -> null
    }
}

/** The server's `{"detail": {"message": ...}}`, which is written for the farmer. */
internal fun Response<*>.serverMessage(json: Json): String =
    runCatching {
        json.parseToJsonElement(errorBody()!!.string())
            .jsonObject["detail"]!!.jsonObject["message"]!!.jsonPrimitive.content
    }.getOrElse { "The server refused the command (HTTP ${code()})." }
