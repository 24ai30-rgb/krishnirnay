package com.krishinirnay.feature.audit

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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.audit.AuditEvent
import com.krishinirnay.core.audit.AuditInputs
import com.krishinirnay.core.audit.AuditScan
import com.krishinirnay.core.audit.DecisionDiff
import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.EmptyState
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.LoadingState
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.nameFor
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.audit.AuditMapper

@Composable
fun AuditDetailScreen(
    onBack: () -> Unit,
    onOpenEntry: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuditDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val event = state.event

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = "Decision Details", onBack = onBack) },
    ) { innerPadding ->
        when {
            !state.isLoaded -> Column(Modifier.fillMaxSize().padding(innerPadding)) { LoadingState() }
            event == null -> Column(Modifier.fillMaxSize().padding(innerPadding)) {
                EmptyState(icon = Icons.Rounded.History, message = "This record is no longer available. Older records are removed automatically to keep history small.")
            }
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Header(event)

                SectionHeader(if (event.isSimulation) "Simulated result" else "Recommendation")
                KnCard {
                    DecisionBlock(event.decision, showRules = true)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Rule set: ${event.decision.ruleSetLabel.ifBlank { "unknown" }} · Engine ${event.decision.engineVersion.ifBlank { "unknown" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                event.simulation?.let { sim ->
                    SectionHeader("Compared with the real field")
                    KnCard {
                        Text("Actual recommendation at that time", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DecisionBlock(sim.baselineDecision)
                        Spacer(Modifier.height(8.dp))
                        Text("What changed in the simulation", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        DiffBlock(DecisionDiff.between(sim.baselineDecision, event.decision))
                        if (sim.changedFields.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Inputs changed: " + sim.changedFields.joinToString { it.lowercase().replace('_', ' ') },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        state.baselineEvent?.let {
                            TextButton(onClick = { onOpenEntry(it.eventId) }) { Text("Open the real decision this started from") }
                        }
                    }
                    sim.alternatives.forEach { alt ->
                        KnCard {
                            Text(
                                "Alternative: " + alt.action.lowercase().replace('_', ' '),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            DecisionBlock(alt.decision)
                            Spacer(Modifier.height(4.dp))
                            DiffBlock(DecisionDiff.between(sim.baselineDecision, alt.decision))
                        }
                    }
                    KnCard {
                        Text("Rule-based scenario estimate", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Not a prediction, and not a real sensor event. Nothing was changed in the field or on any device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                SectionHeader(if (event.isSimulation) "Scenario inputs" else "Data used")
                KnCard {
                    InputsBlock(event.inputs, event.dataSource)
                }

                SectionHeader("Model results at that time")
                KnCard {
                    ScanLine("Crop disease scan", event.modelOutputs.disease)
                    Spacer(Modifier.height(6.dp))
                    ScanLine("Pest scan", event.modelOutputs.pest)
                }

                if (event.dataQuality.isNotEmpty()) {
                    SectionHeader(if (event.isSimulation) "Keep in mind" else "Data quality notes")
                    KnCard { FlagList(event.dataQuality) }
                }

                if (!event.isSimulation) {
                    if (state.relatedSimulations.isNotEmpty()) {
                        SectionHeader("What-if runs from this decision")
                        KnCard {
                            state.relatedSimulations.forEach {
                                TextButton(onClick = { onOpenEntry(it.eventId) }) { Text(formatAuditTime(it.createdAtMillis)) }
                            }
                        }
                    }
                    OutcomeSection(
                        outcomes = state.outcomes,
                        justSaved = state.outcomeSaved,
                        onSubmit = viewModel::submitOutcome,
                    )
                }

                SectionHeader("Storage")
                KnCard {
                    Text(
                        "Saved on this device only (works offline). Cloud sync is not enabled, so this record has not been uploaded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = {
                        viewModel.exportJson()?.let { shareAuditJson(context, it, "KrishiNirnay decision record") }
                    }) { Text("Export this record (JSON)") }
                    Text(
                        "ID ${event.eventId} · schema v${event.schemaVersion}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Header(event: AuditEvent) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(formatAuditTime(event.createdAtMillis), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (event.isSimulation) Tag("Simulation", KrishiTheme.colors.info) else Tag("Actual", KrishiTheme.colors.riskLow)
        if (event.dataSource == "MOCK") Tag("Demo data", KrishiTheme.colors.accent)
    }
    val bits = listOfNotNull(event.crop, event.cropStage).joinToString(" · ")
    if (bits.isNotBlank()) Text(bits, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun InputsBlock(inputs: AuditInputs, source: String) {
    val lines = buildList {
        add("Source: ${sourceLabel(source)}")
        add("Soil moisture: ${"%.0f".format(inputs.soilMoisturePct)}%")
        add("Temperature: ${inputs.temperatureC?.let { "%.0f°C".format(it) } ?: "not measured"}")
        add("Humidity: ${inputs.humidityPct?.let { "%.0f%%".format(it) } ?: "not measured"}")
        inputs.nitrogenPpm?.let { add("Nitrogen: ${"%.0f".format(it)} ppm") }
        inputs.phosphorusPpm?.let { add("Phosphorus: ${"%.0f".format(it)} ppm") }
        inputs.potassiumPpm?.let { add("Potassium: ${"%.0f".format(it)} ppm") }
        inputs.ph?.let { add("pH: ${"%.1f".format(it)}") }
        inputs.sensorAgeMinutes?.let { add("Reading age when decided: $it min") }
        add("Sensor device: ${if (inputs.deviceOnline) "online" else "offline"}")
        add(
            "Rain outlook: " + when (inputs.rainOutlook) {
                "RAIN_EXPECTED_SOON" -> "rain expected soon"
                "DRY" -> "no rain expected"
                else -> "unknown (no weather data)"
            } + (inputs.rainChancePct?.let { " ($it% chance)" } ?: ""),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ScanLine(title: String, scan: AuditScan?) {
    Column {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (scan == null) {
            Text("No scan was available.", style = MaterialTheme.typography.bodyMedium)
        } else {
            val name = scan.displayName ?: scan.label ?: if (scan.detected == false) "Nothing detected" else "Unknown"
            Text(
                "$name · confidence ${"%.0f".format(scan.confidence * 100)}% · risk ${LocalAppStrings.current.let { s -> s.nameFor(AuditMapper.riskOf(scan.risk)) }}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Model ${scan.modelVersion} · scanned ${formatAuditTime(scan.scannedAtMillis)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OutcomeSection(outcomes: List<FeedbackEntry>, justSaved: Boolean, onSubmit: (FeedbackAction, FeedbackResult?, String?) -> Unit) {
    SectionHeader("What happened? (optional)")
    KnCard {
        Text(
            "Notes you add here are your own report. They are saved next to this record but are not verified by the app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        outcomes.forEach {
            Spacer(Modifier.height(6.dp))
            Text(
                "${formatAuditTime(it.timestamp.toEpochMilli())}: ${actionLabel(it.actionTaken)}" +
                    (it.result?.let { r -> " — ${resultLabel(r)}" } ?: "") + (it.notes?.let { n -> " — \"$n\"" } ?: ""),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Farmer-reported, not verified", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (justSaved) Text("Saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

        var action by rememberSaveable { mutableStateOf<FeedbackAction?>(null) }
        var result by rememberSaveable { mutableStateOf<FeedbackResult?>(null) }
        var note by rememberSaveable { mutableStateOf("") }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackAction.entries.forEach {
                FilterChip(selected = action == it, onClick = { action = it }, label = { Text(actionLabel(it)) })
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackResult.entries.forEach {
                FilterChip(selected = result == it, onClick = { result = if (result == it) null else it }, label = { Text(resultLabel(it)) })
            }
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(280) },
            label = { Text("Note (optional)") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        KnButton(
            text = "Save",
            enabled = action != null,
            onClick = {
                action?.let { onSubmit(it, result, note) }
                action = null; result = null; note = ""
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun actionLabel(a: FeedbackAction) = when (a) {
    FeedbackAction.YES -> "I followed it"
    FeedbackAction.NO -> "I did not follow it"
    FeedbackAction.PARTIALLY -> "Partly followed"
}

private fun resultLabel(r: FeedbackResult) = when (r) {
    FeedbackResult.CROP_IMPROVED -> "Crop improved"
    FeedbackResult.NO_CHANGE -> "No change"
    FeedbackResult.CROP_WORSE -> "Crop got worse"
    FeedbackResult.YIELD_IMPROVED -> "Yield improved"
    FeedbackResult.YIELD_REDUCED -> "Yield reduced"
    FeedbackResult.PEST_REDUCED -> "Pests reduced"
    FeedbackResult.DISEASE_REDUCED -> "Disease reduced"
    FeedbackResult.OTHER -> "Other"
}
