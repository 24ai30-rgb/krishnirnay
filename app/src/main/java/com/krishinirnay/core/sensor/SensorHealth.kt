package com.krishinirnay.core.sensor

import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SensorReading
import kotlin.math.abs
import kotlinx.serialization.Serializable

enum class SensorKind { SOIL_MOISTURE, TEMPERATURE, HUMIDITY, DEVICE }

enum class SensorFault { OUT_OF_RANGE, STUCK, IMPOSSIBLE_JUMP, OFFLINE_TOO_LONG }

@Serializable
data class SensorProblem(val sensor: SensorKind, val fault: SensorFault)

/**
 * When a reading can't be true. These are limits of the electronics and of physics, not farming advice:
 * they only decide whether a number is believed, never what the farmer should do.
 */
object SensorLimits {
    /** The soil value is a percentage between the farmer's own dry and wet calibration points. */
    val SOIL_PCT = 0f..100f

    /** Air temperature a field sensor can really meet. India's record is 51.0 °C (Phalodi, 19 May 2016, IMD). */
    val TEMPERATURE_C = -20f..60f

    /** Relative humidity. 0 % never occurs outdoors; a DHT sensor returns it when its reading failed. */
    val HUMIDITY_PCT = 1f..100f

    /** Outdoors every one of these values moves within half a day because of sun and night. */
    const val STUCK_AFTER_MILLIS = 12 * 60 * 60 * 1000L

    /**
     * "Stuck" needs the same value at several separate looks, at least an hour apart — not two equal numbers.
     * Opening the app four times in half a day is enough; it does not have to run all the time.
     */
    const val STUCK_MIN_LOOKS = 4
    const val LOOK_EVERY_MILLIS = 60 * 60 * 1000L

    /** Two readings this close together can be compared as "one jump". */
    const val JUMP_WINDOW_MILLIS = 10 * 60 * 1000L

    /** Soil can get wet in minutes but dries over days, so only a FALL is impossible (probe pulled out or unplugged). */
    const val SOIL_MAX_FALL_PCT = 30f
    const val TEMPERATURE_MAX_CHANGE_C = 15f
    const val HUMIDITY_MAX_CHANGE_PCT = 50f

    /** After a jump, a new level that stays this long is accepted as real. */
    const val JUMP_HOLD_MILLIS = 60 * 60 * 1000L
    const val JUMP_RECOVERED_WITHIN = 5f

    /** The device reports every few seconds, so half an hour without it is a real outage. */
    const val OFFLINE_TOO_LONG_MILLIS = 30 * 60 * 1000L
}

@Serializable
data class ChannelState(
    val value: Float,
    /** Since when the value has been exactly this. */
    val sinceMillis: Long,
    /** How many looks, an hour or more apart, showed exactly this value. */
    val looks: Int = 1,
    val lastLookMillis: Long,
    val lastSampleMillis: Long,
    val jumpedAtMillis: Long? = null,
    val valueBeforeJump: Float? = null,
)

/** What has to be remembered between two readings. */
@Serializable
data class SensorHealthState(val channels: Map<SensorKind, ChannelState> = emptyMap())

data class SensorCheck(val state: SensorHealthState, val problems: List<SensorProblem>)

object SensorHealth {

    /** [lastSeenMillis] is when the device really reported last; [nowMillis] is the phone's clock. */
    fun check(state: SensorHealthState, reading: SensorReading, lastSeenMillis: Long, nowMillis: Long): SensorCheck {
        if (nowMillis - lastSeenMillis > SensorLimits.OFFLINE_TOO_LONG_MILLIS) {
            // Old numbers say nothing about the sensor itself: keep the state, judge only the connection.
            return SensorCheck(state, listOf(SensorProblem(SensorKind.DEVICE, SensorFault.OFFLINE_TOO_LONG)))
        }
        val at = reading.timestamp.toEpochMilli()
        val values = mapOf(
            SensorKind.SOIL_MOISTURE to reading.soilMoisturePct,
            SensorKind.TEMPERATURE to reading.temperatureC,
            SensorKind.HUMIDITY to reading.humidityPct,
        )
        val channels = values.mapNotNull { (kind, value) ->
            value?.let { kind to next(kind, state.channels[kind], it, at) }
        }.toMap()
        val problems = channels.mapNotNull { (kind, channel) -> faultOf(kind, channel, at)?.let { SensorProblem(kind, it) } }
        return SensorCheck(SensorHealthState(channels), problems)
    }

    private fun faultOf(kind: SensorKind, channel: ChannelState, at: Long): SensorFault? = when {
        !channel.value.isFinite() || channel.value !in rangeOf(kind) -> SensorFault.OUT_OF_RANGE
        channel.jumpedAtMillis != null -> SensorFault.IMPOSSIBLE_JUMP
        channel.looks >= SensorLimits.STUCK_MIN_LOOKS &&
            at - channel.sinceMillis >= SensorLimits.STUCK_AFTER_MILLIS -> SensorFault.STUCK
        else -> null
    }

    private fun next(kind: SensorKind, previous: ChannelState?, value: Float, at: Long): ChannelState {
        if (previous == null) return ChannelState(value, sinceMillis = at, lastLookMillis = at, lastSampleMillis = at)
        if (at <= previous.lastSampleMillis) return previous // the same reading fetched again
        val gap = at - previous.lastSampleMillis

        val heldJump = previous.jumpedAtMillis?.takeIf {
            val recovered = previous.valueBeforeJump?.let { before -> abs(value - before) <= SensorLimits.JUMP_RECOVERED_WITHIN } == true
            !recovered && at - it < SensorLimits.JUMP_HOLD_MILLIS
        }
        val newJump = heldJump == null && previous.jumpedAtMillis == null &&
            gap <= SensorLimits.JUMP_WINDOW_MILLIS && isJump(kind, previous.value, value)

        val unchanged = value == previous.value
        val newLook = !unchanged || at - previous.lastLookMillis >= SensorLimits.LOOK_EVERY_MILLIS
        return ChannelState(
            value = value,
            sinceMillis = if (unchanged) previous.sinceMillis else at,
            looks = if (!unchanged) 1 else if (newLook) previous.looks + 1 else previous.looks,
            lastLookMillis = if (newLook) at else previous.lastLookMillis,
            lastSampleMillis = at,
            jumpedAtMillis = if (newJump) at else heldJump,
            valueBeforeJump = if (newJump) previous.value else previous.valueBeforeJump.takeIf { heldJump != null },
        )
    }

    private fun isJump(kind: SensorKind, from: Float, to: Float): Boolean = when (kind) {
        SensorKind.SOIL_MOISTURE -> from - to >= SensorLimits.SOIL_MAX_FALL_PCT
        SensorKind.TEMPERATURE -> abs(to - from) >= SensorLimits.TEMPERATURE_MAX_CHANGE_C
        SensorKind.HUMIDITY -> abs(to - from) >= SensorLimits.HUMIDITY_MAX_CHANGE_PCT
        SensorKind.DEVICE -> false
    }

    private fun rangeOf(kind: SensorKind) = when (kind) {
        SensorKind.SOIL_MOISTURE, SensorKind.DEVICE -> SensorLimits.SOIL_PCT
        SensorKind.TEMPERATURE -> SensorLimits.TEMPERATURE_C
        SensorKind.HUMIDITY -> SensorLimits.HUMIDITY_PCT
    }
}

/** The reading with every faulty value taken out, so a broken sensor can never drive a decision. */
fun SensorReading.without(problems: List<SensorProblem>): SensorReading {
    val bad = problems.map { it.sensor }.toSet()
    val all = SensorKind.DEVICE in bad
    return copy(
        moistureSource = if (all || SensorKind.SOIL_MOISTURE in bad) MoistureSource.NONE else moistureSource,
        temperatureC = temperatureC.takeUnless { all || SensorKind.TEMPERATURE in bad },
        humidityPct = humidityPct.takeUnless { all || SensorKind.HUMIDITY in bad },
    )
}
