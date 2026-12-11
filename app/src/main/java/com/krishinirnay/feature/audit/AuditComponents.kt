package com.krishinirnay.feature.audit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.krishinirnay.core.audit.AuditDecision
import com.krishinirnay.core.audit.AuditInputs
import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.audit.AuditMapper.toOutcome
import com.krishinirnay.core.audit.DecisionDiff
import com.krishinirnay.core.audit.RiskDimension
import com.krishinirnay.core.audit.humanizeRuleId
import com.krishinirnay.core.data.model.MoistureSource
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.designsystem.components.RiskBadge
import com.krishinirnay.core.designsystem.components.RiskBadgeSize
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.nameFor
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.designsystem.theme.KrishiTheme

/** Plain-language text for a data-quality warning or scenario caveat code. Unknown codes are shown as-is, never hidden. */
fun describeFlag(code: String): String = when (code) {
    "DEMO_DATA" -> "Demo data: these readings are simulated by the app, not from a real field."
    "SENSOR_NOT_LIVE", "BASELINE_NOT_LIVE" -> "Sensor values were the last saved reading, not a live one."
    "SENSOR_STALE" -> "The sensor reading was more than 30 minutes old."
    "DEVICE_OFFLINE" -> "The sensor device was offline."
    "NO_DISEASE_SCAN" -> "No crop-disease scan was available, so crop health was not assessed."
    "NO_PEST_SCAN" -> "No pest scan was available, so pest risk was not assessed."
    "WEATHER_UNAVAILABLE" -> "Weather data was unavailable, so rain was not considered."
    "NO_CROP_PROFILE" -> "No crop was set in the farmer profile."
    "IRRIGATION_EFFECT_ASSUMED" -> "How much irrigation raises soil moisture is an assumption you can change, not a measured result."
    else -> code
}

@Composable
fun riskColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> KrishiTheme.colors.riskLow
    RiskLevel.MEDIUM -> KrishiTheme.colors.riskMedium
    RiskLevel.HIGH -> KrishiTheme.colors.riskHigh
    RiskLevel.UNKNOWN -> KrishiTheme.colors.riskUnknown
}

/** Small colour + text label (never colour alone) for dense comparison rows. */
@Composable
fun RiskChip(level: RiskLevel, modifier: Modifier = Modifier) {
    val color = riskColor(level)
    Text(
        text = LocalAppStrings.current.nameFor(level),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** A small tag such as "Simulation" / "Demo data". */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun FlagList(codes: List<String>, modifier: Modifier = Modifier) {
    if (codes.isEmpty()) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        codes.forEach { code ->
            Row(verticalAlignment = Alignment.Top) {
                Text("•  ", style = MaterialTheme.typography.bodySmall, color = KrishiTheme.colors.accent)
                Text(describeFlag(code), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Overall risk, recommended action, timing and the reasons — rendered with the app's existing localised strings. */
@Composable
fun DecisionBlock(decision: AuditDecision, modifier: Modifier = Modifier, showRules: Boolean = false) {
    val strings = LocalAppStrings.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RiskBadge(level = AuditMapper.riskOf(decision.overallRisk), size = RiskBadgeSize.Compact)
        Text(
            strings.textFor(AuditMapper.recommendationOf(decision.recommendation)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            strings.textFor(AuditMapper.timingOf(decision.timing)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val reasons = decision.reasons.mapNotNull { it.toOutcome() }
        reasons.forEach { reason ->
            Row(verticalAlignment = Alignment.Top) {
                Text("•  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text(strings.textFor(reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (showRules && decision.triggeredRules.isNotEmpty()) {
            Spacer(Modifier.size(2.dp))
            Text("Rules applied", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            decision.triggeredRules.forEach {
                Text(humanizeRuleId(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "What changed between these two decisions" — only differences the engine actually produced. */
@Composable
fun DiffBlock(diff: DecisionDiff, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (diff.isEmpty) {
            Text(
                "Same risks, same recommendation and same rules as the comparison point.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return
        }
        diff.riskChanges.forEach {
            Text(
                "${dimensionLabel(it.dimension)}: ${strings.nameFor(AuditMapper.riskOf(it.from))} → ${strings.nameFor(AuditMapper.riskOf(it.to))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (diff.recommendationChanged) {
            Text("The recommended action changed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
        diff.rulesAdded.forEach {
            Text("Rule now applies: ${humanizeRuleId(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        diff.rulesRemoved.forEach {
            Text("Rule no longer applies: ${humanizeRuleId(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun dimensionLabel(d: RiskDimension) = when (d) {
    RiskDimension.OVERALL -> "Overall risk"
    RiskDimension.WATER_STRESS -> "Water stress"
    RiskDimension.HEAT -> "Heat"
    RiskDimension.CROP_HEALTH -> "Crop health"
    RiskDimension.PEST -> "Pest"
}

/** "43%", "43% (estimated)" or "not known" — an estimate is never shown like a measurement. */
internal fun moistureLabel(inputs: AuditInputs): String = when (inputs.moistureSource) {
    MoistureSource.NONE.name -> "not known"
    MoistureSource.ESTIMATED.name -> "%.0f%% (estimated)".format(inputs.soilMoisturePct)
    else -> "%.0f%%".format(inputs.soilMoisturePct)
}
