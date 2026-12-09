package com.krishinirnay.core.audit

enum class RiskDimension { OVERALL, WATER_STRESS, HEAT, CROP_HEALTH, PEST }

data class RiskChange(val dimension: RiskDimension, val from: String, val to: String)

/** What differs between two decisions — used to answer "why did the recommendation change?" without guessing. */
data class DecisionDiff(
    val riskChanges: List<RiskChange>,
    val recommendationChanged: Boolean,
    val rulesAdded: List<String>,
    val rulesRemoved: List<String>,
) {
    val isEmpty: Boolean get() = riskChanges.isEmpty() && !recommendationChanged && rulesAdded.isEmpty() && rulesRemoved.isEmpty()

    companion object {
        fun between(from: AuditDecision, to: AuditDecision): DecisionDiff {
            val pairs = listOf(
                Triple(RiskDimension.OVERALL, from.overallRisk, to.overallRisk),
                Triple(RiskDimension.WATER_STRESS, from.waterStressRisk, to.waterStressRisk),
                Triple(RiskDimension.HEAT, from.heatRisk, to.heatRisk),
                Triple(RiskDimension.CROP_HEALTH, from.cropHealthRisk, to.cropHealthRisk),
                Triple(RiskDimension.PEST, from.pestRisk, to.pestRisk),
            )
            return DecisionDiff(
                riskChanges = pairs.filter { it.second != it.third }.map { RiskChange(it.first, it.second, it.third) },
                recommendationChanged = from.recommendation != to.recommendation,
                rulesAdded = to.triggeredRules - from.triggeredRules.toSet(),
                rulesRemoved = from.triggeredRules - to.triggeredRules.toSet(),
            )
        }
    }
}

/** `WATER_STRESS_FROM_MOISTURE_HIGH` -> `Water stress from moisture high`. */
fun humanizeRuleId(id: String): String = id.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
