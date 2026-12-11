package com.krishinirnay.core.pump

import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.network.IrrigationApiService
import com.krishinirnay.core.network.dto.IrrigationCommandRequestDto
import com.krishinirnay.core.network.dto.IrrigationDeviceDto
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The ESP32 over Wi-Fi: straight from the phone, or through the laptop when only that one is there.
 *
 * AUTO is decided on the phone by [PumpRules], so that rain and the crop stage count; the board itself is put in
 * MANUAL then. If the farmer chose the board's own AUTO (soil moisture only) on the Wi-Fi pump screen, the app leaves
 * the starting to the board. The board keeps its own longest run in hardware in both cases.
 */
@Singleton
class WifiPump @Inject constructor(private val api: IrrigationApiService, private val farm: FarmStores) : PumpDevice {
    private val _link = MutableStateFlow(PumpLink(PumpLinkState.NOT_SET_UP))
    override val link: StateFlow<PumpLink> = _link.asStateFlow()

    private var device: IrrigationDeviceDto? = null

    /** Asks the board how it is. When it does not answer, the last report stays and grows old: see [PumpRules.isSilent]. */
    suspend fun refresh(): Boolean {
        val seen = orNull { api.getState().device } ?: return false
        device = seen
        _link.value = PumpLink(PumpLinkState.READY, statusOf(seen, farm.pumpSettings.read().wifiAuto, System.currentTimeMillis()))
        return seen.online
    }

    override suspend fun send(command: PumpCommand): Boolean {
        val board = device ?: return false
        // It has no power sensor, and an ON that comes by itself much later would be dangerous.
        if (command.waitForPower == true) return false
        val boardDecides = board.mode == PumpMode.AUTO.name
        var ok = true
        // OFF comes first, whatever else is asked.
        if (command.on == false) ok = order(IrrigationCommandRequestDto("pump_off"))
        command.mode?.let { mode ->
            farm.pumpSettings.update { it.copy(wifiAuto = mode == PumpMode.AUTO) }
            if (boardDecides) ok = order(IrrigationCommandRequestDto("set_mode", mode = PumpMode.MANUAL.name)) && ok
        }
        command.maxRunMinutes?.let {
            val change = IrrigationCommandRequestDto(
                "set_config", dry_threshold = board.dry_threshold, target_threshold = board.target_threshold,
                max_runtime_s = it * 60, cooldown_s = board.cooldown_s,
            )
            ok = order(change) && ok
        }
        if (command.on == true && !(boardDecides && command.mode == null)) ok = ok && order(IrrigationCommandRequestDto("pump_on"))
        refresh()
        return ok
    }

    /** True when the board says it did it. Through the laptop that takes a moment, directly it is at once. */
    private suspend fun order(request: IrrigationCommandRequestDto): Boolean {
        val sent = orNull { api.sendCommand(request).takeIf { it.isSuccessful }?.body() } ?: return false
        if (sent.state != PENDING) return sent.state == DONE
        return withTimeoutOrNull(CONFIRM_WAIT_MS) {
            while (true) {
                delay(CONFIRM_LOOK_MS)
                val now = orNull { api.getState().command } ?: continue
                if (now.id != sent.id) return@withTimeoutOrNull false
                if (now.state != PENDING) return@withTimeoutOrNull now.state == DONE
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false
    }

    private suspend fun <T> orNull(call: suspend () -> T?): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) { // not reachable, or an answer that is not the pump's
        null
    }

    companion object {
        private const val PENDING = "pending"
        private const val DONE = "acked"
        private const val CONFIRM_WAIT_MS = 10_000L
        private const val CONFIRM_LOOK_MS = 400L

        internal fun statusOf(device: IrrigationDeviceDto, phoneAuto: Boolean, now: Long): PumpStatus {
            val seen = now - (device.last_seen_s * 1000).toLong()
            val started = if (device.pump_on) seen - (device.pump_on_for_s * 1000).toLong() else null
            return PumpStatus(
                commandOn = device.pump_on,
                commandAt = started,
                mode = if (phoneAuto || device.mode == PumpMode.AUTO.name) PumpMode.AUTO else PumpMode.MANUAL,
                maxRunMinutes = ((device.max_runtime_s + 59) / 60).coerceAtLeast(1),
                running = device.pump_on,
                startedAt = started,
                lastSeen = seen,
                deviceStopReason = stopReasonOf(device.last_stop_reason),
                silentAfter = PumpRules.SILENT_AFTER_WIFI,
            )
        }

        /** The texts are the sketch's own, see firmware/krishinirnay_irrigation. */
        internal fun stopReasonOf(text: String?): StopReason? = when (text) {
            null -> null
            "max runtime reached" -> StopReason.MAX_TIME
            "target moisture reached" -> StopReason.SOIL_WET_ENOUGH
            "turned off manually", "emergency stop", "switched to manual" -> StopReason.FARMER
            else -> StopReason.DEVICE_STOPPED
        }
    }
}

/** The pump in Live Mode: over Wi-Fi when the board is near, else over the internet if that is set up. */
@Singleton
class LivePump @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
    settings: SettingsRepository,
    private val wifi: WifiPump,
    private val online: FirebasePump,
) : PumpDevice {
    override val link: StateFlow<PumpLink> = combine(wifi.link, online.link) { _, _ -> current().link.value }
        .stateIn(scope, SharingStarted.Eagerly, wifi.link.value)

    init {
        scope.launch {
            settings.appMode.collectLatest { mode ->
                while (mode == AppMode.LIVE) delay(if (wifi.refresh()) LOOK_EVERY_MS else LOOK_AGAIN_MS)
            }
        }
    }

    override suspend fun send(command: PumpCommand): Boolean = current().send(command)

    private fun current(): PumpDevice {
        val near = wifi.link.value
        val nearNow = near.state == PumpLinkState.READY && !PumpRules.isSilent(near.status, System.currentTimeMillis())
        return if (nearNow || online.link.value.state == PumpLinkState.NOT_SET_UP) wifi else online
    }

    private companion object {
        const val LOOK_EVERY_MS = 2_000L
        const val LOOK_AGAIN_MS = 5_000L
    }
}
