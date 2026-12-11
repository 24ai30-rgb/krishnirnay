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

/** What went wrong, as a type — the screen turns it into the farmer's language. */
sealed interface IrrigationError {
    data object Unreachable : IrrigationError
    data object Esp32Offline : IrrigationError
    data class InvalidSettings(val problem: SettingsProblem) : IrrigationError
    /** Anything else the server refused; [message] is the server's own text when it sent one. */
    data class Server(val message: String?, val httpCode: Int) : IrrigationError
}

enum class SettingsProblem { MISSING, PERCENT_RANGE, ORDER, RUNTIME_RANGE, COOLDOWN_RANGE }

data class IrrigationUiState(
    val loading: Boolean = true,
    val state: IrrigationStateDto? = null,
    val serverUnreachable: Boolean = false,
    val sending: Boolean = false,
    val commandError: IrrigationError? = null,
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
        val problem = validateSettings(dry, target, maxRuntime, cooldown)
        if (problem != null) {
            _uiState.update { it.copy(commandError = IrrigationError.InvalidSettings(problem)) }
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
            .onSuccess { state -> _uiState.update { it.copy(loading = false, state = state, serverUnreachable = false) } }
            .onFailure { _uiState.update { it.copy(loading = false, serverUnreachable = true) } }
    }

    private fun send(request: IrrigationCommandRequestDto) {
        viewModelScope.launch {
            _uiState.update { it.copy(sending = true, commandError = null) }
            val error = runCatching { api.sendCommand(request) }.fold(
                onSuccess = { response -> if (response.isSuccessful) null else response.toIrrigationError(json) },
                onFailure = { IrrigationError.Unreachable },
            )
            _uiState.update { it.copy(sending = false, commandError = error) }
            refresh()
        }
    }
}

/** Same limits the ESP32 enforces; checked here only to give a clear message before sending. */
internal fun validateSettings(dry: String, target: String, maxRuntime: String, cooldown: String): SettingsProblem? {
    val dryPct = dry.toDoubleOrNull()
    val targetPct = target.toDoubleOrNull()
    val runtime = maxRuntime.toIntOrNull()
    val cooldownS = cooldown.toIntOrNull()
    if (dryPct == null || targetPct == null || runtime == null || cooldownS == null) return SettingsProblem.MISSING
    return when {
        dryPct !in 0.0..100.0 || targetPct !in 0.0..100.0 -> SettingsProblem.PERCENT_RANGE
        dryPct >= targetPct -> SettingsProblem.ORDER
        runtime !in 1..14_400 -> SettingsProblem.RUNTIME_RANGE
        cooldownS !in 0..3600 -> SettingsProblem.COOLDOWN_RANGE
        else -> null
    }
}

/** Reads the server's `{"detail": {"error": ..., "message": ...}}`; "esp32_offline" gets its own translated text. */
internal fun Response<*>.toIrrigationError(json: Json): IrrigationError {
    val detail = runCatching { json.parseToJsonElement(errorBody()!!.string()).jsonObject["detail"]!!.jsonObject }.getOrNull()
    if (detail?.get("error")?.jsonPrimitive?.content == "esp32_offline") return IrrigationError.Esp32Offline
    return IrrigationError.Server(detail?.get("message")?.jsonPrimitive?.content, code())
}
