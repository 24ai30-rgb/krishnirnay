package com.krishinirnay.core.loss

import com.krishinirnay.core.data.model.DiseaseResult
import com.krishinirnay.core.data.model.PestResult
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.WeatherCondition
import com.krishinirnay.core.data.model.WeatherState
import com.krishinirnay.core.decision.DecisionRules
import com.krishinirnay.core.decision.forecastIsUsable
import com.krishinirnay.core.diary.day
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable

enum class LossCause { STORM, HAIL, HEAVY_RAIN, PEST_DISEASE, OTHER }

/** The photos that show a loss best, in the order the app asks for them. */
enum class PhotoStep { WHOLE_FIELD, CLOSE_UP, LANDMARK }

/** One damage the farmer wants to report. */
@Serializable
data class LossCase(
    val happenedAtMillis: Long,
    val cause: LossCause? = null,
    /** The farmer's own estimate. */
    val damagePct: Int? = null,
    /** Complaint number from the helpline or the app. */
    val docket: String = "",
    val reportedAtMillis: Long? = null,
)

/** [fine]: events the farmer answered with "My crop is fine". */
@Serializable
data class LossState(val case: LossCase? = null, val fine: List<String> = emptyList())

/** Why the app asks "Was your crop damaged?". [key] is the same for one event all day. */
data class LossTrigger(val cause: LossCause, val key: String)

/** The 72-hour rule of the crop insurance (PMFBY). Pure. */
object CropLoss {
    /**
     * PMFBY: the farmer reports a localised calamity (hailstorm, landslide, inundation, cloud burst, natural fire) within
     * 72 hours: https://www.pib.gov.in/PressReleasePage.aspx?PRID=2191224
     */
    val REPORT_WITHIN: Duration = Duration.ofHours(72)

    fun deadlineMillis(case: LossCase): Long = case.happenedAtMillis + REPORT_WITHIN.toMillis()

    /** Negative when the time is over. */
    fun left(case: LossCase, nowMillis: Long): Duration = Duration.ofMillis(deadlineMillis(case) - nowMillis)

    /** Something that can damage the crop, not older than the reporting time. Null = nothing to ask about. */
    fun trigger(weather: WeatherState, disease: DiseaseResult?, pest: PestResult?, now: Instant): LossTrigger? {
        val today = now.day()
        if (weather.forecastIsUsable(now)) {
            if (weather.condition == WeatherCondition.STORM) return LossTrigger(LossCause.STORM, "STORM:${today.toEpochDay()}")
            if ((weather.rainfallMm ?: 0f) >= DecisionRules.HEAVY_RAIN_MM_PER_DAY) return LossTrigger(LossCause.HEAVY_RAIN, "RAIN:${today.toEpochDay()}")
            weather.recentDays.lastOrNull { it.rainMm >= DecisionRules.HEAVY_RAIN_MM_PER_DAY && it.date > today.minusDays(REPORT_WITHIN.toDays()) }
                ?.let { return LossTrigger(LossCause.HEAVY_RAIN, "RAIN:${it.date.toEpochDay()}") }
        }
        fun fresh(at: Instant) = Duration.between(at, now) < REPORT_WITHIN
        if (disease != null && disease.riskLevel == RiskLevel.HIGH && fresh(disease.scannedAt)) return LossTrigger(LossCause.PEST_DISEASE, "LEAF:${disease.scannedAt.toEpochMilli()}")
        if (pest != null && pest.detected && pest.riskLevel == RiskLevel.HIGH && fresh(pest.scannedAt)) return LossTrigger(LossCause.PEST_DISEASE, "PEST:${pest.scannedAt.toEpochMilli()}")
        return null
    }

    fun shouldAsk(trigger: LossTrigger, state: LossState): Boolean = trigger.key !in state.fine && state.case?.let { it.reportedAtMillis == null } != true
}
