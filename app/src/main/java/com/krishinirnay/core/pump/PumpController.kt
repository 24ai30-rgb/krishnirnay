package com.krishinirnay.core.pump

import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.di.LiveSource
import com.krishinirnay.core.data.di.MockSource
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.data.repository.FieldStateRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.decision.stormExpected
import com.krishinirnay.core.decision.toRainOutlook
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything the pump card and the pump screen show. */
data class PumpView(
    val link: PumpLink,
    val field: PumpFacts = PumpFacts(),
    /** What AUTO is waiting for; null while it runs or in MANUAL. */
    val waiting: WaitReason? = null,
    /** Newest first. */
    val runs: List<PumpRun> = emptyList(),
    val demo: Boolean = false,
) {
    val status get() = link.status
}

/**
 * The only place that sends commands to the pump: the farmer's taps, and [PumpRules] on every [check]. While the app
 * is open it checks every few seconds; [PumpWorker] does it when the app is closed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PumpController @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
    private val settings: SettingsRepository,
    @MockSource private val mock: PumpDevice,
    @LiveSource private val live: PumpDevice,
    private val fieldState: FieldStateRepository,
    private val weather: WeatherRepository,
    private val farm: FarmStores,
) {
    private val demo get() = settings.appMode.value == AppMode.MOCK
    private val lock = Mutex()
    private var lastStop: StopReason? = null

    val view: Flow<PumpView> = settings.appMode.flatMapLatest { mode ->
        val isDemo = mode == AppMode.MOCK
        combine(device(isDemo).link, fieldState.fieldState, weather.weather, farm.pumpRuns.flow, farm.pumpSettings.flow) { link, field, sky, runs, choices ->
            val mine = runs.filter { it.demo == isDemo }
            val facts = factsOf(field, sky, mine, choices)
            val step = PumpRules.next(link.status, facts, System.currentTimeMillis())
            PumpView(link, facts, (step as? PumpStep.Stay)?.reason, mine.asReversed(), isDemo)
        }
    }

    fun start() {
        scope.launch {
            while (true) {
                check()
                delay(CHECK_EVERY_MS)
            }
        }
    }

    /** One look at pump and field: log runs, then do what the rules say. */
    suspend fun check(now: Long = System.currentTimeMillis()) = lock.withLock {
        val isDemo = demo
        val device = device(isDemo)
        val link = device.link.value
        if (link.state != PumpLinkState.READY) return@withLock
        log(link.status, isDemo, now)
        val runs = farm.pumpRuns.read().filter { it.demo == isDemo }
        when (val step = PumpRules.next(link.status, factsOf(fieldState.fieldState.value, weather.weather.value, runs, farm.pumpSettings.read()), now)) {
            PumpStep.Start -> device.send(PumpCommand(on = true, waitForPower = false))
            is PumpStep.Stop -> stop(device, step.reason)
            is PumpStep.Stay -> Unit
        }
        log(device.link.value.status, isDemo, now)
    }

    /** The farmer's own ON. Rain or "not needed" does not block it: the screen has asked them first. */
    suspend fun turnOn(whenPowerReturns: Boolean = false): Boolean =
        act { it.send(PumpCommand(on = true, mode = PumpMode.MANUAL, waitForPower = whenPowerReturns)) }

    /** Always possible. Also leaves AUTO, or the pump would start again by itself. */
    suspend fun turnOff(): Boolean = act { stop(it, StopReason.FARMER, PumpMode.MANUAL) }

    suspend fun setMode(mode: PumpMode): Boolean = act { it.send(PumpCommand(mode = mode)) }

    suspend fun setMaxRunMinutes(minutes: Int): Boolean = act { it.send(PumpCommand(maxRunMinutes = minutes)) }

    suspend fun setStopAt(percent: Float) = farm.pumpSettings.update { it.copy(stopAtMoisturePct = percent) }

    private suspend fun act(what: suspend (PumpDevice) -> Boolean): Boolean {
        val isDemo = demo
        val ok = lock.withLock { what(device(isDemo)).also { log(device(isDemo).link.value.status, isDemo, System.currentTimeMillis()) } }
        check()
        return ok
    }

    private suspend fun stop(device: PumpDevice, reason: StopReason, mode: PumpMode? = null): Boolean {
        val sent = device.send(PumpCommand(on = false, mode = mode, waitForPower = false))
        if (sent) lastStop = reason
        return sent
    }

    /** Writes the run log, and a finished run as a watering: the no-sensor estimate, the savings and the diary read that. */
    private suspend fun log(status: PumpStatus, isDemo: Boolean, now: Long) {
        val before = farm.pumpRuns.read()
        val after = PumpLog.update(before, status, lastStop, fieldState.fieldState.value.decision.decisionId, isDemo, now)
        if (after == before) return
        farm.pumpRuns.update { after }
        val ended = after.lastOrNull { it.demo == isDemo }?.takeIf { run -> run.endMillis != null && before.any { it.startMillis == run.startMillis && it.endMillis == null } } ?: return
        lastStop = null
        val hours = ended.minutes!! / 60f
        val flow = farm.settings.read().flowLitresPerHour
        farm.waterings.update { (it + WateringRecord(ended.startMillis, flow?.times(hours), isDemo, hours)).takeLast(FarmStores.MAX_WATERINGS) }
    }

    private fun device(isDemo: Boolean) = if (isDemo) mock else live

    private fun factsOf(field: FieldState, sky: WeatherState, runs: List<PumpRun>, choices: PumpSettings) = PumpFacts(
        action = field.decision.irrigationAction,
        measuredMoisturePct = field.sensors.soilMoisturePct.takeIf { field.deviceStatus.isOnline && field.sensors.moistureSource == MoistureSource.SENSOR },
        rainSoon = sky.toRainOutlook() == RainOutlook.RAIN_EXPECTED_SOON,
        storm = sky.stormExpected(),
        stopAtMoisturePct = choices.stopAtMoisturePct,
        lastRunEndedAt = runs.lastOrNull { it.endMillis != null }?.endMillis,
    )

    private companion object {
        const val CHECK_EVERY_MS = 5_000L
    }
}
