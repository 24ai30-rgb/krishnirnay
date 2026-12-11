package com.krishinirnay.feature.simulation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.MockControls
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.followup.FollowUpRepository
import com.krishinirnay.core.mock.DemoHistory
import com.krishinirnay.core.mock.SensorScenario
import com.krishinirnay.core.pump.MockPump
import com.krishinirnay.core.sensor.SensorFault
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SimulationUiState(
    val isMockModeActive: Boolean = false,
)

/**
 * Lets the app be demonstrated and tested end to end without physical ESP32
 * hardware — see [SensorScenario]. Every control here is a genuine no-op
 * while Live Mode is active (never fakes a LIVE reading); [uiState] reflects
 * that so the screen can explain why the buttons currently do nothing.
 */
@HiltViewModel
class SimulationViewModel @Inject constructor(
    private val fieldStateRepository: FieldStateRepository,
    settingsRepository: SettingsRepository,
    private val followUps: FollowUpRepository,
    private val mockPump: MockPump,
    private val demoHistory: DemoHistory,
) : ViewModel() {

    private val mockControls: MockControls? = fieldStateRepository as? MockControls

    val uiState: StateFlow<SimulationUiState> = settingsRepository.appMode
        .map { SimulationUiState(isMockModeActive = it == AppMode.MOCK) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SimulationUiState())

    fun applyScenario(scenario: SensorScenario) {
        mockControls?.applySensorScenario(scenario)
    }

    fun breakSensor(fault: SensorFault) {
        mockControls?.simulateSensorFault(fault)
    }

    fun threeDaysLater() {
        viewModelScope.launch { followUps.threeDaysLater() }
    }

    fun setPower(on: Boolean) = mockPump.setPower(on)

    fun setPumpSilent(silent: Boolean) = mockPump.setSilent(silent)

    fun fillSampleMonths() {
        viewModelScope.launch { demoHistory.fill() }
    }

    fun triggerIrrigation() {
        mockControls?.triggerIrrigation()
    }

    fun triggerDeviceDisconnect() {
        mockControls?.triggerDeviceDisconnect()
    }

    fun triggerDeviceReconnect() {
        mockControls?.triggerDeviceReconnect()
    }
}
