package com.krishinirnay.loss

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.FarmLocation
import com.krishinirnay.core.data.model.FarmerProfile
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.designsystem.strings.EnglishStrings
import com.krishinirnay.core.designsystem.strings.HindiStrings
import com.krishinirnay.core.designsystem.strings.MarathiStrings
import com.krishinirnay.core.designsystem.strings.causeName
import com.krishinirnay.core.designsystem.strings.countdownText
import com.krishinirnay.core.designsystem.strings.damageSummary
import com.krishinirnay.core.diary.DiaryEntry
import com.krishinirnay.core.diary.DiaryKind
import com.krishinirnay.core.loss.CropLoss
import com.krishinirnay.core.loss.LossCase
import com.krishinirnay.core.loss.LossCause
import com.krishinirnay.core.loss.LossState
import com.krishinirnay.core.waterbalance.PastDay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CropLossTest {
    private val local = LocalDateTime.of(2026, 7, 20, 18, 0)
    private val now: Instant = local.atZone(ZoneId.systemDefault()).toInstant()

    private fun weather(condition: WeatherCondition = WeatherCondition.SUNNY, today: Float? = null, daysAgo: Long = 1, rain: Float = 0f) = WeatherState(
        locationLabel = "x", currentTempC = 30, condition = condition, windKph = 5, humidityPct = 50, rainChancePct = 0, rainInHoursLabel = "", daily = emptyList(),
        rainfallMm = today, status = DataSourceStatus.LIVE, recentDays = listOf(PastDay(local.toLocalDate().minusDays(daysAgo), 30f, 22f, rain)), fetchedAt = now,
    )

    private fun disease(risk: RiskLevel = RiskLevel.HIGH, hoursAgo: Long = 1) = DiseaseResult("rust", "Soybean — rust", 0.9f, risk, "m", now.minusSeconds(hoursAgo * 3600))
    private fun pest(risk: RiskLevel = RiskLevel.HIGH) = PestResult(true, "aphids", 0.9f, risk, "m", now)
    private fun trigger(weather: WeatherState = weather(), disease: DiseaseResult? = null, pest: PestResult? = null) = CropLoss.trigger(weather, disease, pest, now)

    @Test
    fun `what makes the app ask about damage`() {
        assertNull(trigger())
        assertEquals(LossCause.STORM, trigger(weather(WeatherCondition.STORM))?.cause)
        assertEquals(LossCause.HEAVY_RAIN, trigger(weather(today = 64.5f))?.cause)
        assertNull(trigger(weather(today = 64f)))
        assertEquals(LossCause.HEAVY_RAIN, trigger(weather(rain = 90f, daysAgo = 2))?.cause)
        assertNull("older than 72 hours", trigger(weather(rain = 90f, daysAgo = 4)))
        assertEquals(LossCause.PEST_DISEASE, trigger(disease = disease())?.cause)
        assertEquals(LossCause.PEST_DISEASE, trigger(pest = pest())?.cause)
        assertNull(trigger(disease = disease(RiskLevel.MEDIUM), pest = pest(RiskLevel.MEDIUM)))
        assertNull(trigger(disease = disease(hoursAgo = 80)))
        assertNull("no forecast, no guess", trigger(weather(WeatherCondition.STORM).copy(status = DataSourceStatus.UNAVAILABLE)))
    }

    @Test
    fun `my crop is fine is asked once per event`() {
        val storm = trigger(weather(WeatherCondition.STORM))!!
        val state = LossState(fine = listOf(storm.key))
        assertFalse(CropLoss.shouldAsk(storm, state))
        assertTrue(CropLoss.shouldAsk(storm.copy(key = "STORM:1"), state))
        assertFalse("a case is already open", CropLoss.shouldAsk(storm.copy(key = "STORM:1"), LossState(case = LossCase(now.toEpochMilli()))))
        assertTrue(CropLoss.shouldAsk(storm, LossState(case = LossCase(1, reportedAtMillis = 2))))
    }

    @Test
    fun `the clock runs 72 hours from the damage`() {
        val case = LossCase(happenedAtMillis = now.toEpochMilli())
        assertEquals(Duration.ofHours(72), CropLoss.left(case, now.toEpochMilli()))
        assertEquals(Duration.ofHours(24), CropLoss.left(case, now.plusSeconds(48 * 3600).toEpochMilli()))
        assertTrue(CropLoss.left(case, now.plusSeconds(73 * 3600).toEpochMilli()).isNegative)
        assertEquals("71:59:05", countdownText(Duration.ofHours(72).minusSeconds(55)))
        assertEquals("00:00:00", countdownText(Duration.ofSeconds(-5)))
    }

    @Test
    fun `the damage summary holds what the farmer gave and nothing else`() {
        val profile = FarmerProfile("Asha", "98000", "", 2f, listOf("Soybean"), farmLocation = FarmLocation("Maharashtra", "Kolhapur", "", "Kagal"))
        val photos = listOf(DiaryEntry("p", now.toEpochMilli(), DiaryKind.DAMAGE, photo = "a.jpg", latitude = 16.70499, longitude = 74.24329), DiaryEntry("q", now.toEpochMilli(), DiaryKind.DAMAGE, photo = "b.jpg"))
        val text = EnglishStrings.damageSummary(profile, LossCase(now.toEpochMilli(), LossCause.HAIL, damagePct = 50), photos)
        listOf("Asha", "98000", "Kagal", "Kolhapur", "Soybean", "2 acres", "Hail", "50%", "Photos: 2", "16.70499, 74.24329").forEach { assertTrue("$it in\n$text", it in text) }
        val empty = EnglishStrings.damageSummary(FarmerProfile("", "", "", 0f, emptyList()), LossCase(now.toEpochMilli()), emptyList())
        assertFalse(empty, "null" in empty || "0 acres" in empty || "Photos" in empty)
    }

    @Test
    fun `every cause has a name in all three languages`() = LossCause.entries.forEach { cause ->
        assertEquals(3, listOf(EnglishStrings, HindiStrings, MarathiStrings).map { it.causeName(cause) }.filter { it.isNotBlank() }.toSet().size)
    }
}
