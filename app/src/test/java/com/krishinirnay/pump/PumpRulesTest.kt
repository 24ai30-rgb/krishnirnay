package com.krishinirnay.pump

import com.krishinirnay.core.decision.IrrigationAction
import com.krishinirnay.core.pump.PumpFacts
import com.krishinirnay.core.pump.PumpLog
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpRules
import com.krishinirnay.core.pump.PumpRules.MINUTE
import com.krishinirnay.core.pump.PumpStatus
import com.krishinirnay.core.pump.PumpStep
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.pump.WaitReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every safety rule of the pump, one by one. */
class PumpRulesTest {
    private val now = 1_000_000_000_000L
    private val ready = PumpStatus(mode = PumpMode.AUTO, lastSeen = now - 5_000, hasPower = true)
    private val dry = PumpFacts(action = IrrigationAction.IRRIGATE, measuredMoisturePct = 15f)

    private fun running(mode: PumpMode = PumpMode.AUTO, minutes: Long = 10) =
        ready.copy(commandOn = true, running = true, mode = mode, commandAt = now - minutes * MINUTE, startedAt = now - minutes * MINUTE)

    private fun next(pump: PumpStatus, field: PumpFacts = dry) = PumpRules.next(pump, field, now)

    @Test
    fun `auto starts when the engine says irrigate and everything is fine`() = assertEquals(PumpStep.Start, next(ready))

    @Test
    fun `manual never starts by itself`() = assertEquals(PumpStep.Stay(), next(ready.copy(mode = PumpMode.MANUAL)))

    @Test
    fun `a board limited to seconds rests two minutes, a field pump half an hour`() {
        fun restsFor(maxRunMinutes: Int, minutesAgo: Long) =
            next(ready.copy(maxRunMinutes = maxRunMinutes), dry.copy(lastRunEndedAt = now - minutesAgo * MINUTE)) == PumpStep.Stay(WaitReason.RESTING)
        assertEquals(listOf(true, false), listOf(restsFor(1, 1), restsFor(1, 3)))
        PumpRules.MAX_RUN_CHOICES.forEach { assertEquals(listOf(true, false), listOf(restsFor(it, 29), restsFor(it, 31))) }
    }

    @Test
    fun `auto waits, and says why`() {
        val cases = listOf(
            Triple(ready.copy(lastSeen = now - 3 * MINUTE), dry, WaitReason.DEVICE_SILENT),
            Triple(ready.copy(lastSeen = null), dry, WaitReason.DEVICE_SILENT),
            Triple(ready.copy(hasPower = false), dry, WaitReason.NO_POWER),
            Triple(ready, dry.copy(storm = true), WaitReason.STORM),
            Triple(ready, dry.copy(lastRunEndedAt = now - 5 * MINUTE), WaitReason.RESTING),
            // An estimate is not a measurement: advice yes, switching a pump no.
            Triple(ready, dry.copy(measuredMoisturePct = null), WaitReason.MOISTURE_NOT_MEASURED),
            Triple(ready, dry.copy(rainSoon = true), WaitReason.RAIN_SOON),
        ) + (IrrigationAction.entries - IrrigationAction.IRRIGATE).map { Triple(ready, dry.copy(action = it), WaitReason.NOT_NEEDED) }
        cases.forEach { (pump, field, reason) -> assertEquals(PumpStep.Stay(reason), next(pump, field)) }
    }

    @Test
    fun `a device without a power sensor can still be used`() = assertEquals(PumpStep.Start, next(ready.copy(hasPower = null)))

    @Test
    fun `auto starts again after the rest`() = assertEquals(PumpStep.Start, next(ready, dry.copy(lastRunEndedAt = now - 31 * MINUTE)))

    @Test
    fun `auto stops when the soil is wet enough, not before`() {
        assertEquals(PumpStep.Stay(), next(running(), dry.copy(measuredMoisturePct = 39f)))
        assertEquals(PumpStep.Stop(StopReason.SOIL_WET_ENOUGH), next(running(), dry.copy(measuredMoisturePct = 40f)))
        assertEquals(PumpStep.Stay(), next(running(), dry.copy(measuredMoisturePct = 55f, stopAtMoisturePct = 60f)))
        assertEquals(PumpStep.Stay(), next(running(PumpMode.MANUAL), dry.copy(measuredMoisturePct = 90f)))
    }

    @Test
    fun `the longest run ends every run, also a manual one`() {
        PumpMode.entries.forEach { mode ->
            assertEquals(PumpStep.Stay(), next(running(mode, minutes = 59)))
            assertEquals(PumpStep.Stop(StopReason.MAX_TIME), next(running(mode, minutes = 60)))
        }
        assertEquals(60, PumpStatus().maxRunMinutes)
        assertEquals(PumpStep.Stop(StopReason.MAX_TIME), next(running(minutes = 15).copy(maxRunMinutes = 15)))
    }

    @Test
    fun `two minutes without a report switch the pump off`() {
        PumpMode.entries.forEach { mode ->
            assertEquals(PumpStep.Stay(), next(running(mode).copy(lastSeen = now - 2 * MINUTE)))
            assertEquals(PumpStep.Stop(StopReason.DEVICE_SILENT), next(running(mode).copy(lastSeen = now - 2 * MINUTE - 1)))
        }
    }

    @Test
    fun `a storm pauses auto but the farmer's own run is theirs to stop`() {
        assertEquals(PumpStep.Stop(StopReason.STORM), next(running(), dry.copy(storm = true)))
        assertEquals(PumpStep.Stay(), next(running(PumpMode.MANUAL), dry.copy(storm = true)))
    }

    @Test
    fun `a power cut ends the run instead of a surprise restart`() =
        assertEquals(PumpStep.Stop(StopReason.NO_POWER), next(running().copy(hasPower = false)))

    @Test
    fun `waiting for power survives a silent device and ends after a day`() {
        val waiting = ready.copy(mode = PumpMode.MANUAL, commandOn = true, waitForPower = true, commandAt = now - 5 * 60 * MINUTE, lastSeen = now - 5 * 60 * MINUTE, hasPower = false)
        assertEquals(PumpStep.Stay(), next(waiting))
        assertEquals(PumpStep.Stop(StopReason.WAITED_TOO_LONG), next(waiting.copy(commandAt = now - 25 * 60 * MINUTE)))
    }

    @Test
    fun `a pump that did not start or stopped by itself is switched off`() {
        val notStarted = running(minutes = 2).copy(running = false)
        assertEquals(PumpStep.Stop(StopReason.DEVICE_STOPPED), next(notStarted))
        assertEquals(PumpStep.Stop(StopReason.MAX_TIME), next(notStarted.copy(deviceStopReason = StopReason.MAX_TIME)))
        assertEquals(PumpStep.Stay(), next(notStarted.copy(commandAt = now - 20_000)))
    }

    // --- run log ---

    private fun log(runs: List<com.krishinirnay.core.pump.PumpRun>, pump: PumpStatus, pending: StopReason? = null, at: Long = now) =
        PumpLog.update(runs, pump, pending, "d-1", demo = false, now = at)

    @Test
    fun `a run is logged from the device's own report`() {
        val started = log(emptyList(), running())
        assertEquals(now - 10 * MINUTE, started.single().startMillis)
        assertNull(started.single().endMillis)
        assertEquals(started, log(started, running()))

        val ended = log(started, ready.copy(running = false), StopReason.SOIL_WET_ENOUGH).single()
        assertEquals(10f, ended.minutes!!, 0.01f)
        assertEquals(StopReason.SOIL_WET_ENOUGH, ended.stopReason)
        assertEquals("d-1", ended.decisionId)
    }

    @Test
    fun `when the device goes silent only the seen part counts`() {
        val started = log(emptyList(), running())
        val ended = log(started, running().copy(lastSeen = now), at = now + 30 * MINUTE).single()
        assertEquals(10f, ended.minutes!!, 0.01f)
        assertEquals(StopReason.DEVICE_SILENT, ended.stopReason)
    }

    @Test
    fun `demo runs and real runs are kept apart`() {
        val real = log(emptyList(), running())
        val both = PumpLog.update(real, running(), null, "d-2", demo = true, now = now)
        assertEquals(listOf(false, true), both.map { it.demo })
        assertNull(PumpLog.update(both, ready.copy(running = false), StopReason.FARMER, "", demo = true, now = now).first().endMillis)
    }

    @Test
    fun `before the farmer's own ON the app names what speaks against it, worst first`() {
        assertEquals(emptyList<WaitReason>(), PumpRules.doubts(dry))
        assertEquals(emptyList<WaitReason>(), PumpRules.doubts(PumpFacts(action = IrrigationAction.UNKNOWN)))
        assertEquals(
            listOf(WaitReason.STORM, WaitReason.RAIN_SOON, WaitReason.NOT_NEEDED),
            PumpRules.doubts(PumpFacts(action = IrrigationAction.SKIP_RAIN, storm = true, rainSoon = true)),
        )
    }
}
