package com.krishinirnay.feature.pump

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.designsystem.components.ChoiceChips
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.components.SpeakButton
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.minutesText
import com.krishinirnay.core.designsystem.strings.pumpAuto
import com.krishinirnay.core.designsystem.strings.pumpAutoConfirmTitle
import com.krishinirnay.core.designsystem.strings.pumpAutoHint
import com.krishinirnay.core.designsystem.strings.pumpHistory
import com.krishinirnay.core.designsystem.strings.pumpLongestRun
import com.krishinirnay.core.designsystem.strings.pumpNoRuns
import com.krishinirnay.core.designsystem.strings.pumpOverWifi
import com.krishinirnay.core.designsystem.strings.pumpStopAt
import com.krishinirnay.core.designsystem.strings.pumpTitle
import com.krishinirnay.core.designsystem.strings.runText
import com.krishinirnay.core.designsystem.strings.stopText
import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpMode
import com.krishinirnay.core.pump.PumpRules
import com.krishinirnay.core.pump.PumpView
import kotlin.math.roundToInt

@Composable
fun PumpScreen(onBack: () -> Unit, onOpenWifiPump: () -> Unit, viewModel: PumpViewModel = hiltViewModel()) {
    val s = LocalAppStrings.current
    val view = viewModel.view.collectAsStateWithLifecycle().value
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = s.pumpTitle, onBack = onBack) },
    ) { padding ->
        if (view == null) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { KnCard(Modifier.fillMaxWidth()) { PumpControls(view, viewModel) } }
            if (view.link.state == PumpLinkState.READY) item { AutoCard(view, viewModel) }
            item { SectionHeader(s.pumpHistory) }
            if (view.runs.isEmpty()) item { Text(s.pumpNoRuns, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(view.runs.take(SHOWN_RUNS)) { run ->
                KnCard(Modifier.fillMaxWidth()) {
                    Text(s.runText(run), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    run.stopReason?.let { Text(s.stopText(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (!view.demo) {
                item { KnButton(s.pumpOverWifi, onOpenWifiPump, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, icon = Icons.Rounded.Wifi) }
            }
        }
    }
}

@Composable
private fun AutoCard(view: PumpView, viewModel: PumpViewModel) {
    val s = LocalAppStrings.current
    val pump = view.status
    val auto = pump.mode == PumpMode.AUTO
    val hint = s.pumpAutoHint(view.field.stopAtMoisturePct, pump.maxRunMinutes)
    var asking by rememberSaveable { mutableStateOf(false) }

    KnCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toggleable(auto, role = Role.Switch) { on -> if (on) asking = true else viewModel.setMode(PumpMode.MANUAL) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(s.pumpAuto, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Switch(auto, onCheckedChange = null)
            }
            SpeakButton(hint)
        }
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.size(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChips(s.pumpLongestRun, PumpRules.MAX_RUN_CHOICES, pump.maxRunMinutes, s::minutesText, viewModel::setMaxRunMinutes)
            ChoiceChips(s.pumpStopAt, PumpRules.STOP_AT_CHOICES, view.field.stopAtMoisturePct, { "${it.roundToInt()}%" }, viewModel::setStopAt)
        }
    }
    if (asking) {
        PumpConfirmDialog(
            title = s.pumpAutoConfirmTitle,
            confirmLabel = s.pumpAuto,
            // Rain and storm hold AUTO back by themselves, so there is nothing to warn about here.
            doubts = emptyList(),
            onConfirm = { asking = false; viewModel.setMode(PumpMode.AUTO) },
            onDismiss = { asking = false },
        )
    }
}

private const val SHOWN_RUNS = 30
