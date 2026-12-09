package com.krishinirnay.feature.audit

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.audit.AuditEvent
import com.krishinirnay.core.audit.AuditMapper
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.EmptyState
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.LoadingState
import com.krishinirnay.core.designsystem.components.RiskBadge
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.getDefault())

internal fun formatAuditTime(millis: Long): String =
    timeFormat.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/** Opens the system share sheet with [json] as text — no storage permission needed. */
internal fun shareAuditJson(context: Context, json: String, subject: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, json)
    }
    context.startActivity(Intent.createChooser(send, subject))
}

@Composable
fun AuditHistoryScreen(
    onBack: () -> Unit,
    onOpenEntry: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AuditHistoryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = "Decision History", onBack = onBack) },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            if (!state.isLoaded) {
                LoadingState()
                return@Column
            }
            if (state.totalCount == 0) {
                EmptyState(
                    icon = Icons.Rounded.History,
                    message = "No recommendations have been recorded yet. They appear here automatically as your field " +
                        "recommendation changes, and as you run what-if comparisons.",
                )
                return@Column
            }

            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Stored on this device only. Cloud sync is not enabled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AuditTypeFilter.ALL to "All", AuditTypeFilter.ACTUAL to "Actual", AuditTypeFilter.SIMULATED to "Simulations").forEach { (f, label) ->
                        FilterChip(selected = state.type == f, onClick = { viewModel.setType(f) }, label = { Text(label) })
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AuditDateFilter.ANY to "Any time", AuditDateFilter.LAST_DAY to "Last 24 hours",
                        AuditDateFilter.LAST_WEEK to "Last 7 days", AuditDateFilter.LAST_MONTH to "Last 30 days",
                    ).forEach { (f, label) ->
                        FilterChip(selected = state.date == f, onClick = { viewModel.setDate(f) }, label = { Text(label) })
                    }
                }
                if (state.events.isNotEmpty()) {
                    TextButton(onClick = { shareAuditJson(context, viewModel.exportShown(), "KrishiNirnay decision history") }) {
                        Text("Export shown records (JSON, up to ${AuditHistoryViewModel.EXPORT_LIMIT})")
                    }
                }
            }

            if (state.events.isEmpty()) {
                EmptyState(icon = Icons.Rounded.History, message = "No records match these filters.")
            } else {
                LazyColumn(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.events, key = { it.eventId }) { event ->
                        AuditRow(event, hasOutcome = event.eventId in state.withOutcome, onClick = { onOpenEntry(event.eventId) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditRow(event: AuditEvent, hasOutcome: Boolean, onClick: () -> Unit) {
    val strings = LocalAppStrings.current
    KnCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(formatAuditTime(event.createdAtMillis), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            if (event.isSimulation) Tag("Simulation", KrishiTheme.colors.info) else Tag("Actual", KrishiTheme.colors.riskLow)
            if (event.dataSource == "MOCK") Tag("Demo data", KrishiTheme.colors.accent)
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RiskBadge(level = AuditMapper.riskOf(event.decision.overallRisk))
            Text(
                strings.textFor(AuditMapper.recommendationOf(event.decision.recommendation)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "${sourceLabel(event.dataSource)} · soil ${"%.0f".format(event.inputs.soilMoisturePct)}% · " +
                "${event.inputs.temperatureC?.let { "%.0f".format(it) } ?: "—"}°C · humidity ${event.inputs.humidityPct?.let { "%.0f".format(it) } ?: "—"}%",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (hasOutcome) {
            Text("Outcome noted by farmer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (event.dataQuality.isNotEmpty() && !event.isSimulation) {
            Text(
                "${event.dataQuality.size} data note${if (event.dataQuality.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = KrishiTheme.colors.accent,
            )
        }
    }
}

internal fun sourceLabel(source: String) = when (source) {
    "LIVE" -> "Live sensor"
    "CACHED" -> "Saved sensor reading"
    "MOCK" -> "Demo data"
    else -> source.lowercase().replaceFirstChar { it.uppercase() }
}
