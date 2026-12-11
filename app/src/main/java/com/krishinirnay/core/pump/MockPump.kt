package com.krishinirnay.core.pump

import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.di.MockSource
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.MockControls
import com.krishinirnay.core.data.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Mock Mode's pump. It behaves like the sketch in firmware/esp32_pump and waters the simulated field while it runs. */
@Singleton
class MockPump @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
    settings: SettingsRepository,
    @MockSource private val field: FieldStateRepository,
) : PumpDevice {
    private val _link = MutableStateFlow(PumpLink(PumpLinkState.READY, PumpStatus(lastSeen = System.currentTimeMillis(), hasPower = true)))
    override val link: StateFlow<PumpLink> = _link.asStateFlow()

    @Volatile private var power = true
    @Volatile private var silent = false
    private var handledCommandAt: Long? = null

    init {
        scope.launch {
            settings.appMode.collectLatest { mode ->
                while (mode == AppMode.MOCK) {
                    tick(System.currentTimeMillis())
                    delay(1_000)
                }
            }
        }
    }

    override suspend fun send(command: PumpCommand): Boolean {
        val now = System.currentTimeMillis()
        change {
            it.copy(
                commandOn = command.on ?: it.commandOn,
                commandAt = if (command.on != null) now else it.commandAt,
                mode = command.mode ?: it.mode,
                maxRunMinutes = command.maxRunMinutes ?: it.maxRunMinutes,
                waitForPower = command.waitForPower ?: it.waitForPower,
            )
        }
        tick(now)
        return true
    }

    /** Demo: a power cut, or the power coming back. */
    fun setPower(on: Boolean) { power = on }

    /** Demo: the device stops answering (and its own safety stop switches the relay off). */
    fun setSilent(on: Boolean) { silent = on }

    internal fun tick(now: Long) {
        if (!silent) change { report(it, now) }
        (field as? MockControls)?.pumpWaters(_link.value.status.running && !silent)
    }

    /** What the sketch does: a run needs a new command and power, and ends after the longest run time. */
    private fun report(pump: PumpStatus, now: Long): PumpStatus {
        val seen = pump.copy(lastSeen = now, hasPower = power)
        val newCommand = pump.commandAt != handledCommandAt
        return when {
            !pump.commandOn -> seen.copy(running = false).also { handledCommandAt = pump.commandAt }
            pump.running && !power -> seen.copy(running = false, deviceStopReason = StopReason.NO_POWER)
            pump.running && now - (pump.startedAt ?: now) >= pump.maxRunMinutes * PumpRules.MINUTE ->
                seen.copy(running = false, deviceStopReason = StopReason.MAX_TIME)
            !pump.running && power && newCommand -> {
                handledCommandAt = pump.commandAt
                seen.copy(running = true, startedAt = now, waitForPower = false, deviceStopReason = null)
            }
            else -> seen
        }
    }

    private fun change(to: (PumpStatus) -> PumpStatus) = _link.update { it.copy(status = to(it.status)) }
}
