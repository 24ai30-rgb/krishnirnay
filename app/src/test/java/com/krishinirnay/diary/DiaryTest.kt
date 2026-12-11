package com.krishinirnay.diary

import com.krishinirnay.core.data.local.FarmSettings
import com.krishinirnay.core.data.local.WateringRecord
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DecisionOutput
import com.krishinirnay.core.data.model.DeviceStatus
import com.krishinirnay.core.data.model.FarmLocation
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.FieldState
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.SensorReading
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.diaryDetail
import com.krishinirnay.core.designsystem.strings.diaryTitle
import com.krishinirnay.core.diary.Diary
import com.krishinirnay.core.diary.DiaryEntry
import com.krishinirnay.core.diary.DiaryKind
import com.krishinirnay.core.diary.seasonReport
import com.krishinirnay.core.pump.PumpRun
import com.krishinirnay.core.pump.StopReason
import com.krishinirnay.core.waterbalance.PastDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiaryTest {
    private val today = LocalDate.of(2026, 7, 20)
    private fun at(day: LocalDate, hour: Int = 9) = day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant()
    private val now = at(today, 18).toEpochMilli()

    private fun field(
        recommendation: RecommendationOutcome = RecommendationOutcome.PlanIrrigationSoon, source: MoistureSource = MoistureSource.SENSOR, online: Boolean = true,
    ) = FieldState(
        fieldId = "f", sensors = SensorReading(31f, 29f, 60f, timestamp = at(today), moistureSource = source),
        deviceStatus = DeviceStatus(isOnline = online, lastSeenAt = at(today)),
        decision = DecisionOutput(RiskLevel.MEDIUM, RiskLevel.MEDIUM, RiskLevel.LOW, RiskLevel.UNKNOWN, recommendation, 1f, emptyList(), decisionId = "d1"),
        dataSource = AppMode.LIVE,
    )

    private fun weather(condition: WeatherCondition = WeatherCondition.SUNNY, rainYesterday: Float = 0f) = WeatherState(
        locationLabel = "x", currentTempC = 30, condition = condition, windKph = 5, humidityPct = 50, rainChancePct = 0, rainInHoursLabel = "", daily = emptyList(),
        status = DataSourceStatus.LIVE, recentDays = listOf(PastDay(today.minusDays(1), 30f, 22f, rainYesterday)), fetchedAt = at(today),
    )

    @Test
    fun `a decision and one sensor snapshot a day are noted once`() {
        val first = Diary.add(emptyList(), Diary.of(field()))
        assertEquals(listOf(DiaryKind.DECISION, DiaryKind.SENSOR), first.map { it.kind })
        assertEquals("PlanIrrigationSoon", first[0].code)
        assertEquals(31f, first[1].moisturePct)
        assertEquals(first, Diary.add(first, Diary.of(field())))
    }

    @Test
    fun `no advice and no measurement leave no trace`() {
        assertTrue(Diary.of(field(RecommendationOutcome.NotEnoughData, MoistureSource.ESTIMATED)).isEmpty())
        assertEquals(listOf(DiaryKind.DECISION), Diary.of(field(online = false)).map { it.kind })
    }

    @Test
    fun `storms and officially heavy rain are weather events, normal rain is not`() {
        assertTrue(Diary.of(weather(rainYesterday = 64.4f), demo = false, now = at(today)).isEmpty())
        val events = Diary.of(weather(WeatherCondition.STORM, rainYesterday = 64.5f), demo = false, now = at(today))
        assertEquals(setOf("STORM", "HEAVY_RAIN"), events.map { it.code }.toSet())
        assertEquals(today.minusDays(1), Instant.ofEpochMilli(events.first { it.code == "HEAVY_RAIN" }.atMillis).atZone(ZoneId.systemDefault()).toLocalDate())
        assertEquals(events, Diary.add(events, Diary.of(weather(WeatherCondition.STORM, rainYesterday = 64.5f), demo = false, now = at(today, 11))))
        assertTrue(Diary.of(weather(WeatherCondition.STORM).copy(status = DataSourceStatus.UNAVAILABLE), demo = false, now = at(today)).isEmpty())
    }

    @Test
    fun `the timeline adds pump runs and hand waterings without counting one twice`() {
        val runs = listOf(
            PumpRun(now - 7_200_000, now - 3_600_000, auto = true, stopReason = StopReason.SOIL_WET_ENOUGH),
            PumpRun(now - 60_000), // still running
            PumpRun(now - 9_000_000, now - 8_000_000, demo = true),
        )
        val waterings = listOf(WateringRecord(now - 7_200_000, litres = 20_000f, hours = 1f), WateringRecord(now - 90_000_000), WateringRecord(5, demo = true))
        val lines = Diary.timeline(emptyList(), runs, waterings, demo = false)
        assertEquals(2, lines.size)
        assertEquals(1f, lines[0].hours)
        assertEquals(20_000f, lines[0].litres)
        assertNull(lines[1].hours)
        assertTrue(lines.zipWithNext().all { (a, b) -> a.atMillis >= b.atMillis })
    }

    @Test
    fun `the oldest entries drop out first, and the farmer's photos of damage last`() {
        val full = (1..Diary.MAX_ENTRIES).map { DiaryEntry("e$it", it.toLong(), if (it == 1) DiaryKind.DAMAGE else DiaryKind.SENSOR, photo = if (it == 1) "p.jpg" else null) }
        val after = Diary.add(full, listOf(DiaryEntry("new", 9_999, DiaryKind.SPRAY)))
        assertEquals(Diary.MAX_ENTRIES, after.size)
        assertEquals("e1", after.first().id)
        assertFalse(after.any { it.id == "e2" })
        assertEquals("new", after.last().id)
    }

    @Test
    fun `every kind of entry has words in all three languages`() {
        val samples = listOf(
            DiaryEntry("1", now, DiaryKind.DECISION, code = "IrrigateSevere"), DiaryEntry("2", now, DiaryKind.WATERING, code = "MAX_TIME", hours = 1.5f, litres = 1000f),
            DiaryEntry("3", now, DiaryKind.SPRAY, note = "Neem oil"), DiaryEntry("4", now, DiaryKind.FERTILIZER, note = "DAP"),
            DiaryEntry("5", now, DiaryKind.LEAF, code = "Soybean — rust", sure = 0.9f), DiaryEntry("6", now, DiaryKind.PEST, code = "aphids", sure = 0.8f),
            DiaryEntry("7", now, DiaryKind.DAMAGE, code = "WHOLE_FIELD"), DiaryEntry("8", now, DiaryKind.SENSOR, moisturePct = 30f, temperatureC = 28f),
            DiaryEntry("9", now, DiaryKind.WEATHER, code = "HEAVY_RAIN", rainMm = 80f), DiaryEntry("10", now, DiaryKind.SOIL_CARD), DiaryEntry("11", now, DiaryKind.NOTE, note = "x"),
        )
        assertEquals(DiaryKind.entries.toSet(), samples.map { it.kind }.toSet())
        samples.forEach { entry ->
            val titles = listOf(EnglishStrings, HindiStrings, MarathiStrings).map { it.diaryTitle(entry) }
            assertTrue("$titles", titles.none { it.isBlank() } && titles[0] != titles[1])
            listOf(EnglishStrings, HindiStrings, MarathiStrings).forEach { assertFalse(it.diaryDetail(entry).contains("null")) }
        }
    }

    @Test
    fun `the season report starts at sowing and adds up only what is known`() {
        val profile = FarmerProfile("Asha", "", "", 2f, listOf("Soybean"), farmLocation = FarmLocation("Maharashtra", "Kolhapur", "", "Kagal"), sowingDate = at(today.minusDays(40)))
        val entries = listOf(
            DiaryEntry("w1", at(today.minusDays(3)).toEpochMilli(), DiaryKind.WATERING, hours = 2f, litres = 40_000f),
            DiaryEntry("w2", at(today.minusDays(9)).toEpochMilli(), DiaryKind.WATERING),
            DiaryEntry("s1", at(today.minusDays(5)).toEpochMilli(), DiaryKind.SPRAY, note = "Neem oil"),
            DiaryEntry("p1", at(today.minusDays(2)).toEpochMilli(), DiaryKind.DAMAGE, code = "CLOSE_UP", photo = "a.jpg", latitude = 16.70499, longitude = 74.24329),
            DiaryEntry("old", at(today.minusDays(90)).toEpochMilli(), DiaryKind.SPRAY, note = "last season"),
        )
        val report = EnglishStrings.seasonReport(profile, FarmSettings(farmerId = "1234"), entries, now, demo = false)

        assertEquals(today.minusDays(40), report.from)
        assertEquals(4, report.lines.size)
        assertEquals("oldest first", "w2", report.lines.first().id)
        val totals = report.totals.toMap()
        assertEquals("2", totals["Waterings"])
        assertTrue(totals.getValue("Water used").startsWith("40,000 litres") && "1" in totals.getValue("Water used"))
        assertEquals("1", totals["Sprays"])
        assertTrue(report.facts.any { it.second == "1234" } && report.facts.any { "Kagal" in it.second })
        assertTrue("16.70499, 74.24329" in report.lines.last().place.orEmpty())
        assertFalse(report.demo)
        assertTrue(report.facts.none { it.second.isBlank() })
    }
}
