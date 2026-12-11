package com.krishinirnay.core.pump

import com.krishinirnay.core.decision.DecisionRules
import com.krishinirnay.core.decision.IrrigationAction

enum class PumpMode { MANUAL, AUTO }

/** Why a run ended. The names are also what the device writes as `stopReason` (see docs/firebase-schema.md). */
enum class StopReason { FARMER, MAX_TIME, SOIL_WET_ENOUGH, STORM, NO_POWER, DEVICE_SILENT, DEVICE_STOPPED, WAITED_TOO_LONG }

/** Why AUTO is on but the pump is not running, in the order they are checked. */
enum class WaitReason { DEVICE_SILENT, NO_POWER, STORM, RESTING, MOISTURE_NOT_MEASURED, RAIN_SOON, NOT_NEEDED }

/** `pumps/{farmerId}` as last read. Times are epoch milliseconds, null = never. */
data class PumpStatus(
    // Written by the app
    val commandOn: Boolean = false,
    val commandAt: Long? = null,
    val mode: PumpMode = PumpMode.MANUAL,
    val maxRunMinutes: Int = PumpRules.DEFAULT_MAX_RUN_MINUTES,
    /** "Irrigate when power returns": the device starts by itself as soon as it sees power. */
    val waitForPower: Boolean = false,
    // Reported by the device
    val running: Boolean = false,
    val startedAt: Long? = null,
    val lastSeen: Long? = null,
    /** Null when the device has no power sensor. */
    val hasPower: Boolean? = null,
    val deviceStopReason: StopReason? = null,
    /** A device on the same Wi-Fi is asked every 2 seconds, one over the internet reports more rarely. */
    val silentAfter: Long = PumpRules.SILENT_AFTER,
)

/** What the rules need to know about the field right now. */
data class PumpFacts(
    val action: IrrigationAction = IrrigationAction.UNKNOWN,
    /** Only a value a sensor really measured just now. Never an estimate. */
    val measuredMoisturePct: Float? = null,
    val rainSoon: Boolean = false,
    val storm: Boolean = false,
    val stopAtMoisturePct: Float = PumpRules.DEFAULT_STOP_AT_PCT,
    val lastRunEndedAt: Long? = null,
)

sealed interface PumpStep {
    data object Start : PumpStep
    data class Stop(val reason: StopReason) : PumpStep

    /** Nothing to do. [reason] is set when AUTO would like to water but must not. */
    data class Stay(val reason: WaitReason? = null) : PumpStep
}

/**
 * Every safety rule for the pump, in one pure function. AUTO listens to the Decision Engine's [IrrigationAction] and
 * to nothing else: no model and no LLM can start the pump. The device keeps its own maximum run time too, so water
 * stops even when the phone is off.
 *
 * The minutes below are safety settings of this app, not agronomic values.
 */
object PumpRules {
    const val DEFAULT_MAX_RUN_MINUTES = 60
    val MAX_RUN_CHOICES = listOf(15, 30, 60, 120, 180, 240)

    /** The level at which the Decision Engine itself stops asking for water. The farmer can raise it. */
    const val DEFAULT_STOP_AT_PCT = DecisionRules.SOIL_MOISTURE_MEDIUM_RISK_BELOW_PCT
    val STOP_AT_CHOICES = listOf(40f, 50f, 60f, 70f)

    const val MINUTE = 60_000L

    /** No report for this long: the pump is switched off, because nobody can see it any more. */
    const val SILENT_AFTER = 2 * MINUTE
    const val SILENT_AFTER_WIFI = 20_000L

    /** How long the device may take to switch the relay after a command. */
    const val START_GRACE = MINUTE

    /** AUTO rests this long after a run, so the water can sink in before the soil is judged again. */
    private const val REST = 30 * MINUTE

    /** Shorter only for a board whose own longest run is a few minutes or seconds: a model on a table, not a field. */
    private fun restAfter(pump: PumpStatus) = minOf(REST, 2 * pump.maxRunMinutes * MINUTE)

    /** "When power returns" is forgotten after a day: the field may not need it any more. */
    const val WAIT_LIMIT = 24 * 60 * MINUTE

    fun isSilent(pump: PumpStatus, now: Long) = now - (pump.lastSeen ?: 0) > pump.silentAfter

    /** What to tell the farmer before their own ON. It never blocks them. */
    fun doubts(field: PumpFacts): List<WaitReason> = listOfNotNull(
        WaitReason.STORM.takeIf { field.storm },
        WaitReason.RAIN_SOON.takeIf { field.rainSoon },
        WaitReason.NOT_NEEDED.takeIf { field.action == IrrigationAction.SKIP || field.action == IrrigationAction.SKIP_RAIN },
    )

    fun next(pump: PumpStatus, field: PumpFacts, now: Long): PumpStep = if (pump.commandOn) whileOn(pump, field, now) else whileOff(pump, field, now)

    private fun whileOn(pump: PumpStatus, field: PumpFacts, now: Long): PumpStep {
        val sinceCommand = now - (pump.commandAt ?: 0)
        if (pump.waitForPower && !pump.running) {
            // The device may well be dark until the power is back, so silence is no reason to give up here.
            return if (sinceCommand > WAIT_LIMIT) PumpStep.Stop(StopReason.WAITED_TOO_LONG) else PumpStep.Stay()
        }
        return when {
            isSilent(pump, now) && sinceCommand > SILENT_AFTER -> PumpStep.Stop(StopReason.DEVICE_SILENT)
            pump.hasPower == false -> PumpStep.Stop(StopReason.NO_POWER)
            pump.running && now - (pump.startedAt ?: pump.commandAt ?: 0) >= pump.maxRunMinutes * MINUTE -> PumpStep.Stop(StopReason.MAX_TIME)
            !pump.running && sinceCommand > START_GRACE -> PumpStep.Stop(pump.deviceStopReason ?: StopReason.DEVICE_STOPPED)
            pump.mode == PumpMode.AUTO && field.storm -> PumpStep.Stop(StopReason.STORM)
            pump.mode == PumpMode.AUTO && field.measuredMoisturePct != null && field.measuredMoisturePct >= field.stopAtMoisturePct ->
                PumpStep.Stop(StopReason.SOIL_WET_ENOUGH)
            else -> PumpStep.Stay()
        }
    }

    private fun whileOff(pump: PumpStatus, field: PumpFacts, now: Long): PumpStep {
        if (pump.mode == PumpMode.MANUAL) return PumpStep.Stay()
        val wait = when {
            isSilent(pump, now) -> WaitReason.DEVICE_SILENT
            pump.hasPower == false -> WaitReason.NO_POWER
            field.storm -> WaitReason.STORM
            field.lastRunEndedAt != null && now - field.lastRunEndedAt < restAfter(pump) -> WaitReason.RESTING
            field.measuredMoisturePct == null -> WaitReason.MOISTURE_NOT_MEASURED
            field.rainSoon -> WaitReason.RAIN_SOON
            field.action != IrrigationAction.IRRIGATE -> WaitReason.NOT_NEEDED
            else -> return PumpStep.Start
        }
        return PumpStep.Stay(wait)
    }
}
