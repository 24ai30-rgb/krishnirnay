package com.krishinirnay.feature.whatif

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.audit.AuditMapper.toAudit
import com.krishinirnay.core.audit.DecisionDiff
import com.krishinirnay.core.common.toRelativeLabel
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.decision.RainOutlook
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.EmptyState
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.LoadingState
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.components.StatusBadge
import com.krishinirnay.core.designsystem.motion.enterStagger
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.simulation.ScenarioField
import com.krishinirnay.core.simulation.ScenarioInputs
import com.krishinirnay.core.simulation.ScenarioPolicy
import com.krishinirnay.core.simulation.ScenarioPreset
import com.krishinirnay.core.simulation.ScenarioResult
import com.krishinirnay.feature.audit.DecisionBlock
import com.krishinirnay.feature.audit.DiffBlock
import com.krishinirnay.feature.audit.FlagList
import com.krishinirnay.feature.audit.Tag

@Composable
fun WhatIfScreen(
    onBack: () -> Unit,
    onOpenAuditEntry: (String) -> Unit,
    onOpenAuditHistory: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WhatIfViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = "What-If Lab", onBack = onBack) },
    ) { innerPadding ->
        val ready = state.baseline as? WhatIfBaseline.Ready
        val inputs = state.inputs
        if (ready == null || inputs == null) {
            Column(Modifier.fillMaxSize().padding(innerPadding)) {
                if (state.baseline is WhatIfBaseline.Unavailable && state.inputs == null && !state.isRunning) {
                    EmptyState(
                        icon = Icons.Rounded.Science,
                        message = "No sensor reading is available yet, so there is nothing real to start a scenario from. " +
                            "Connect the field sensor (or switch to Demo mode in Settings) and come back.",
                    )
                } else {
                    LoadingState()
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Try a hypothetical change and see how the app's rules would react. These are rule-based scenario " +
                    "estimates, not forecasts, and nothing here changes your real field data or controls any device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            BaselineCard(ready, inputs, Modifier.enterStagger(0))

            SectionHeader("Scenario")
            PresetRow(
                selected = state.preset,
                rainAvailable = ready.rainAvailable,
                onSelect = viewModel::onPreset,
            )
            state.notice?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = KrishiTheme.colors.accent)
            }

            val changed = com.krishinirnay.core.simulation.ScenarioSimulator.changedFields(ready.baseline.toInputs(), inputs)
            KnCard(modifier = Modifier.enterStagger(1)) {
                ScenarioSlider(
                    label = "Soil moisture",
                    unit = "%",
                    value = inputs.soilMoisturePct,
                    range = ScenarioPolicy.MOISTURE_MIN..ScenarioPolicy.MOISTURE_MAX,
                    changed = ScenarioField.SOIL_MOISTURE in changed,
                    onChange = { v -> viewModel.onEdit { it.copy(soilMoisturePct = v) } },
                )
                // No slider for a value the device doesn't measure — there is nothing real to start from.
                val temperature = inputs.temperatureC
                if (temperature != null) {
                    ScenarioSlider(
                        label = "Temperature",
                        unit = "°C",
                        value = temperature,
                        range = ScenarioPolicy.TEMPERATURE_MIN..ScenarioPolicy.TEMPERATURE_MAX,
                        changed = ScenarioField.TEMPERATURE in changed,
                        onChange = { v -> viewModel.onEdit { it.copy(temperatureC = v) } },
                    )
                } else {
                    Text("Temperature: not measured by your device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val humidity = inputs.humidityPct
                if (humidity != null) {
                    ScenarioSlider(
                        label = "Humidity",
                        unit = "%",
                        value = humidity,
                        range = ScenarioPolicy.HUMIDITY_MIN..ScenarioPolicy.HUMIDITY_MAX,
                        changed = ScenarioField.HUMIDITY in changed,
                        onChange = { v -> viewModel.onEdit { it.copy(humidityPct = v) } },
                    )
                } else {
                    Text("Humidity: not measured by your device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Rain soon", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (ready.rainAvailable) {
                        FilterChip(
                            selected = inputs.rainOutlook == RainOutlook.DRY,
                            onClick = { viewModel.onEdit { it.copy(rainOutlook = RainOutlook.DRY) } },
                            label = { Text("No") },
                        )
                        FilterChip(
                            selected = inputs.rainOutlook == RainOutlook.RAIN_EXPECTED_SOON,
                            onClick = { viewModel.onEdit { it.copy(rainOutlook = RainOutlook.RAIN_EXPECTED_SOON) } },
                            label = { Text("Yes") },
                        )
                    } else {
                        Text("Weather unavailable", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (ScenarioField.RAIN in changed) ChangedMark()
            }

            KnCard(modifier = Modifier.enterStagger(2)) {
                ScenarioSlider(
                    label = "Assumed soil moisture after irrigating",
                    unit = "%",
                    value = state.postIrrigationMoisturePct,
                    range = ScenarioPolicy.MOISTURE_MIN..ScenarioPolicy.MOISTURE_MAX,
                    changed = false,
                    onChange = viewModel::onPostIrrigationMoisture,
                )
                Text(
                    "The app has no soil-water model, so this level is your assumption. It starts at the point where the " +
                        "current rules stop treating soil as water-stressed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.validationError?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = KrishiTheme.colors.riskHigh)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                KnButton(
                    text = "Reset",
                    onClick = viewModel::reset,
                    style = KnButtonStyle.Secondary,
                    modifier = Modifier.weight(1f),
                )
                KnButton(
                    text = "Compare",
                    onClick = viewModel::runComparison,
                    icon = Icons.Rounded.WaterDrop,
                    loading = state.isRunning,
                    modifier = Modifier.weight(2f),
                )
            }

            state.comparison?.let { comparison ->
                ComparisonSection(
                    comparison = comparison,
                    stale = state.comparisonStale,
                    actual = ready.actualDecision.toAudit(),
                    onOpenAuditEntry = onOpenAuditEntry,
                )
            }

            TextButton(onClick = onOpenAuditHistory, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("View decision history")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BaselineCard(ready: WhatIfBaseline.Ready, scenario: ScenarioInputs, modifier: Modifier = Modifier) {
    val strings = LocalAppStrings.current
    val sensors = ready.baseline.sensors
    KnCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Current field (real)",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            StatusBadge(ready.dataSource)
        }
        Spacer(Modifier.height(4.dp))
        val updated = ready.lastUpdated?.toRelativeLabel(strings)
        Text(
            when {
                ready.dataSource == DataSourceStatus.MOCK -> "Demo data generated by the app, not a real sensor."
                updated != null -> "Last updated $updated"
                else -> "Update time unknown"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Soil moisture ${"%.0f".format(sensors.soilMoisturePct)}%  ·  ${sensors.temperatureC?.let { "%.0f".format(it) } ?: "—"}°C  ·  " +
                "humidity ${sensors.humidityPct?.let { "%.0f".format(it) } ?: "—"}%  ·  rain ${rainLabel(ready.baseline.rainOutlook)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Text("Actual recommendation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DecisionBlock(ready.actualDecision.toAudit())
    }
}

private fun rainLabel(outlook: RainOutlook) = when (outlook) {
    RainOutlook.RAIN_EXPECTED_SOON -> "expected soon"
    RainOutlook.DRY -> "not expected"
    RainOutlook.UNKNOWN -> "unknown"
}

@Composable
private fun PresetRow(selected: ScenarioPreset, rainAvailable: Boolean, onSelect: (ScenarioPreset) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presetLabels.forEach { (preset, label) ->
            FilterChip(
                selected = selected == preset,
                enabled = preset != ScenarioPreset.RAIN_EXPECTED || rainAvailable,
                onClick = { onSelect(preset) },
                label = { Text(label) },
            )
        }
    }
}

private val presetLabels = listOf(
    ScenarioPreset.CURRENT to "Current conditions",
    ScenarioPreset.HOT_AND_DRY to "Hot and dry day",
    ScenarioPreset.RAIN_EXPECTED to "Rain expected",
    ScenarioPreset.LOW_SOIL_MOISTURE to "Low soil moisture",
    ScenarioPreset.CUSTOM to "Custom",
)

@Composable
private fun ScenarioSlider(
    label: String,
    unit: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    changed: Boolean,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (changed) {
                ChangedMark()
                Spacer(Modifier.padding(horizontal = 4.dp))
            }
            Text("${"%.0f".format(value)}$unit", style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange(Math.round(it).toFloat()) },
            valueRange = range,
            modifier = Modifier.semantics { contentDescription = "$label, ${"%.0f".format(value)} $unit" },
        )
    }
}

@Composable
private fun ChangedMark() = Tag("changed", KrishiTheme.colors.info)

@Composable
private fun ComparisonSection(
    comparison: Comparison,
    stale: Boolean,
    actual: com.krishinirnay.core.audit.AuditDecision,
    onOpenAuditEntry: (String) -> Unit,
) {
    SectionHeader("Comparison")
    if (stale) {
        Text(
            "You changed the scenario after this comparison. Press Compare again to update it.",
            style = MaterialTheme.typography.bodySmall,
            color = KrishiTheme.colors.accent,
        )
    }
    ScenarioCard("If you wait", comparison.wait, actual)
    ScenarioCard("If you irrigate now", comparison.irrigateNow, actual)

    KnCard {
        Text("Rule-based scenario estimate", style = MaterialTheme.typography.titleSmall)
        Text(
            "Results come from the same rules that produce your real recommendation. They are not predictions of yield, " +
                "water saved, disease or money, and the actual recommendation above stays the one to follow.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (comparison.auditEventId != null) {
            Text("Saved to your decision history as a simulation.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { onOpenAuditEntry(comparison.auditEventId) }) { Text("View audit entry") }
        } else if (comparison.saveFailed) {
            Text(
                "Could not save this comparison to the decision history on this device.",
                style = MaterialTheme.typography.bodySmall,
                color = KrishiTheme.colors.riskHigh,
            )
        }
    }
}

@Composable
private fun ScenarioCard(title: String, result: ScenarioResult, actual: com.krishinirnay.core.audit.AuditDecision) {
    val decision = result.decision.toAudit()
    KnCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Tag("Simulation", KrishiTheme.colors.info)
        }
        Spacer(Modifier.height(8.dp))
        DecisionBlock(decision)
        Spacer(Modifier.height(8.dp))
        Text("Compared with the actual recommendation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DiffBlock(DecisionDiff.between(actual, decision))
        if (result.caveats.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Keep in mind", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlagList(result.caveats.map { it.name })
        }
    }
}
