package com.krishinirnay.feature.pump

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.pump.PumpController
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpView
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [failed]: the last order did not reach the pump. */
data class PumpOrder(val sending: Boolean = false, val failed: Boolean = false)

@HiltViewModel
class PumpViewModel @Inject constructor(private val controller: PumpController) : ViewModel() {
    val view: StateFlow<PumpView?> = controller.view.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _order = MutableStateFlow(PumpOrder())
    val order: StateFlow<PumpOrder> = _order.asStateFlow()

    fun turnOn(whenPowerReturns: Boolean) = send { controller.turnOn(whenPowerReturns) }
    fun turnOff() = send { controller.turnOff() }
    fun setMode(mode: PumpMode) = send { controller.setMode(mode) }
    fun setMaxRunMinutes(minutes: Int) = send { controller.setMaxRunMinutes(minutes) }
    fun setStopAt(percent: Float) { viewModelScope.launch { controller.setStopAt(percent) } }

    private fun send(order: suspend () -> Boolean) {
        viewModelScope.launch {
            _order.value = PumpOrder(sending = true)
            _order.value = PumpOrder(failed = !order())
        }
    }
}
