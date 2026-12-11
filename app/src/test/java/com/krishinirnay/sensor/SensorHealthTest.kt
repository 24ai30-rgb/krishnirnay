package com.krishinirnay.sensor

import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.sensor.SensorCheck
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorHealth
import com.krishinirnay.core.sensor.SensorHealthState
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.sensor.SensorProblem
import com.krishinirnay.core.sensor.without
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorHealthTest {
    private val start = Instant.parse("2026-12-11T06:00:00Z")
    private val minute = 60L
    private val hour = 3600L

    private fun reading(at: Long, soil: Float = 50f, temp: Float? = 28f, hum: Float? = 55f) =
        SensorReading(soilMoisturePct = soil, temperatureC = temp, humidityPct = hum, timestamp = start.plusSeconds(at))

    /** Runs readings one after another, as the app would. */
    private fun run(vararg readings: SensorReading): SensorCheck = readings.fold(SensorCheck(SensorHealthState(), emptyList())) { last, r ->
        SensorHealth.check(last.state, r, r.timestamp.toEpochMilli(), r.timestamp.toEpochMilli())
    }

    private fun soil(fault: SensorFault) = listOf(SensorProblem(SensorKind.SOIL_MOISTURE, fault))

    @Test
    fun `a normal day has no problem`() {
        val day = (0..20).map { reading(it * hour, soil = 60f - it * 0.5f, temp = 20f + it * 0.4f, hum = 70f - it) }
        assertEquals(emptyList<SensorProblem>(), run(*day.toTypedArray()).problems)
    }

    @Test
    fun `impossible values are out of range`() {
        assertEquals(soil(SensorFault.OUT_OF_RANGE), run(reading(0, soil = 163f)).problems)
        assertEquals(soil(SensorFault.OUT_OF_RANGE), run(reading(0, soil = -4f)).problems)
        assertEquals(soil(SensorFault.OUT_OF_RANGE), run(reading(0, soil = Float.NaN)).problems)
        assertEquals(listOf(SensorProblem(SensorKind.TEMPERATURE, SensorFault.OUT_OF_RANGE)), run(reading(0, temp = 85f)).problems)
        assertEquals(listOf(SensorProblem(SensorKind.HUMIDITY, SensorFault.OUT_OF_RANGE)), run(reading(0, hum = 0f)).problems)
    }

    @Test
    fun `the same value for half a day is stuck`() {
        val looks = listOf(0L, 4L, 8L, 12L).map { reading(it * hour, temp = 20f + it, hum = 50f + it) }
        assertEquals(soil(SensorFault.STUCK), run(*looks.toTypedArray()).problems)
    }

    @Test
    fun `two equal readings with the phone off in between are not stuck`() {
        assertEquals(emptyList<SensorProblem>(), run(reading(0), reading(13 * hour, temp = 25f, hum = 60f)).problems)
    }

    @Test
    fun `many equal readings within a few hours are not stuck`() {
        val quick = (0..2000).map { reading(it * 5L) }
        assertEquals(emptyList<SensorProblem>(), run(*quick.toTypedArray()).problems)
    }

    @Test
    fun `a stuck sensor is trusted again once it moves`() {
        val looks = listOf(0L, 4L, 8L, 12L).map { reading(it * hour, temp = 20f + it, hum = 50f + it) }.toTypedArray()
        assertEquals(emptyList<SensorProblem>(), run(*looks, reading(13 * hour, soil = 48f, temp = 33f, hum = 63f)).problems)
    }

    @Test
    fun `soil can't dry out within minutes`() {
        assertEquals(soil(SensorFault.IMPOSSIBLE_JUMP), run(reading(0, soil = 60f), reading(5 * minute, soil = 12f)).problems)
    }

    @Test
    fun `soil getting wet fast is watering, not a fault`() {
        assertEquals(emptyList<SensorProblem>(), run(reading(0, soil = 15f), reading(5 * minute, soil = 80f)).problems)
    }

    @Test
    fun `a slow change of the same size is fine`() {
        assertEquals(emptyList<SensorProblem>(), run(reading(0, soil = 60f), reading(30 * hour, soil = 25f, temp = 26f, hum = 60f)).problems)
    }

    @Test
    fun `after a jump the value stays out until it comes back`() {
        val before = reading(0, soil = 60f)
        val jump = reading(2 * minute, soil = 10f)
        assertEquals(soil(SensorFault.IMPOSSIBLE_JUMP), run(before, jump, reading(20 * minute, soil = 11f)).problems)
        assertEquals(emptyList<SensorProblem>(), run(before, jump, reading(20 * minute, soil = 58f)).problems)
    }

    @Test
    fun `after a jump a level that stays for an hour is accepted`() {
        assertEquals(
            emptyList<SensorProblem>(),
            run(reading(0, soil = 60f), reading(2 * minute, soil = 10f), reading(70 * minute, soil = 10.5f)).problems,
        )
    }

    @Test
    fun `temperature and humidity jumps are noticed`() {
        assertEquals(
            listOf(SensorProblem(SensorKind.TEMPERATURE, SensorFault.IMPOSSIBLE_JUMP)),
            run(reading(0, temp = 28f), reading(minute, temp = 45f)).problems,
        )
        assertEquals(
            listOf(SensorProblem(SensorKind.HUMIDITY, SensorFault.IMPOSSIBLE_JUMP)),
            run(reading(0, hum = 90f), reading(minute, hum = 30f)).problems,
        )
    }

    @Test
    fun `half an hour of silence means the device is offline`() {
        val r = reading(0)
        val seen = r.timestamp.toEpochMilli()
        val ok = SensorHealth.check(SensorHealthState(), r, seen, seen + 29 * 60_000)
        val off = SensorHealth.check(SensorHealthState(), r, seen, seen + 31 * 60_000)
        assertEquals(emptyList<SensorProblem>(), ok.problems)
        assertEquals(listOf(SensorProblem(SensorKind.DEVICE, SensorFault.OFFLINE_TOO_LONG)), off.problems)
    }

    @Test
    fun `the same reading fetched again changes nothing`() {
        assertEquals(run(reading(0)).state, run(reading(0), reading(0)).state)
    }

    @Test
    fun `a faulty value is taken out and the good ones stay`() {
        val clean = reading(0).without(soil(SensorFault.STUCK))
        assertNull(clean.usableMoisturePct)
        assertEquals(28f, clean.temperatureC)

        val offline = reading(0).without(listOf(SensorProblem(SensorKind.DEVICE, SensorFault.OFFLINE_TOO_LONG)))
        assertEquals(MoistureSource.NONE, offline.moistureSource)
        assertTrue(offline.temperatureC == null && offline.humidityPct == null)
    }
}
