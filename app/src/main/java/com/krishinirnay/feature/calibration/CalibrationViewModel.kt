package com.krishinirnay.feature.calibration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.network.IrrigationApiService
import com.krishinirnay.core.network.dto.IrrigationCommandRequestDto
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CalibrationUiState(
    val demo: Boolean = false,
    val connected: Boolean = false,
    /** The sensor's raw signal right now, as the device sends it. */
    val raw: Int? = null,
    val dry: Int? = null,
    val wet: Int? = null,
    val sending: Boolean = false,
    val refused: Boolean = false,
) {
    val ready: Boolean get() = dry != null && wet != null
}

/** Live: the two commands the field device already understands. Demo: a pretend device, so the screen can be shown. */
@HiltViewModel
class CalibrationViewModel @Inject constructor(
    private val api: IrrigationApiService,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val demo = settingsRepository.appMode.value == AppMode.MOCK
    private val _uiState = MutableStateFlow(CalibrationUiState(demo = demo, connected = demo, raw = DEMO_DRY_SIGNAL.takeIf { demo }))
    val uiState: StateFlow<CalibrationUiState> = _uiState.asStateFlow()

    init {
        if (!demo) {
            viewModelScope.launch {
                while (isActive) {
                    refresh()
                    delay(1_500)
                }
            }
        }
    }

    fun saveDry() = save("calibrate_dry") { it.copy(dry = it.raw, raw = DEMO_WET_SIGNAL) }

    fun saveWet() = save("calibrate_wet") { it.copy(wet = it.raw) }

    private fun save(action: String, pretend: (CalibrationUiState) -> CalibrationUiState) {
        if (demo) {
            _uiState.update(pretend)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(sending = true, refused = false) }
            val accepted = runCatching { api.sendCommand(IrrigationCommandRequestDto(action = action)).isSuccessful }.getOrDefault(false)
            _uiState.update { it.copy(sending = false, refused = !accepted) }
            refresh()
        }
    }

    /** Shows only what the device itself reports as saved. */
    private suspend fun refresh() {
        val state = runCatching { api.getState() }.getOrNull()
        val device = state?.device
        _uiState.update {
            it.copy(
                connected = device?.online == true,
                raw = device?.raw,
                dry = device?.cal_dry,
                wet = device?.cal_wet,
                refused = it.refused || (state?.command?.action?.startsWith("calibrate") == true && state.command.state == "rejected"),
            )
        }
    }

    private companion object {
        // Only for the demo device, shown with the Demo label. Real values always come from the farmer's own sensor.
        const val DEMO_DRY_SIGNAL = 3000
        const val DEMO_WET_SIGNAL = 1300
    }
}
