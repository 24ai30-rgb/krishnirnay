package com.krishinirnay.core.pump

import kotlinx.serialization.Serializable

/** The farmer's own pump choices that only the app needs. */
@Serializable
data class PumpSettings(
    val stopAtMoisturePct: Float = PumpRules.DEFAULT_STOP_AT_PCT,
    /** AUTO for the pump device over Wi-Fi. The phone keeps it, because the phone decides. */
    val wifiAuto: Boolean = false,
)

/** One run of the pump. [endMillis] is null while it runs. */
@Serializable
data class PumpRun(
    val startMillis: Long,
    val endMillis: Long? = null,
    /** True when AUTO started it, false when the farmer did. */
    val auto: Boolean = false,
    val stopReason: StopReason? = null,
    /** The decision on the screen when it started. */
    val decisionId: String = "",
    val demo: Boolean = false,
) {
    val minutes: Float? get() = endMillis?.let { (it - startMillis) / 60_000f }
}

/** Turns what the device reports into a run log. Pure. */
object PumpLog {
    const val MAX_RUNS = 300

    /** [pending]: why the app last sent OFF; the device's own reason is used when the app sent nothing. */
    fun update(runs: List<PumpRun>, pump: PumpStatus, pending: StopReason?, decisionId: String, demo: Boolean, now: Long): List<PumpRun> {
        val open = runs.lastOrNull { it.endMillis == null && it.demo == demo }
        val silent = PumpRules.isSilent(pump, now)
        return when {
            open == null && pump.running && !silent -> (
                runs + PumpRun(pump.startedAt ?: now, auto = pump.mode == PumpMode.AUTO, decisionId = decisionId, demo = demo)
                ).takeLast(MAX_RUNS)
            // Nobody saw the end: count only up to the last report, never more.
            open != null && silent -> runs.close(open, pump.lastSeen ?: now, StopReason.DEVICE_SILENT)
            open != null && !pump.running -> runs.close(open, now, pending ?: pump.deviceStopReason ?: StopReason.DEVICE_STOPPED)
            else -> runs
        }
    }

    private fun List<PumpRun>.close(open: PumpRun, end: Long, reason: StopReason) =
        map { if (it === open) it.copy(endMillis = end.coerceAtLeast(open.startMillis), stopReason = reason) else it }
}
