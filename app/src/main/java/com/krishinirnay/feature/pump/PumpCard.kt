package com.krishinirnay.feature.pump

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.cancel
import com.krishinirnay.core.designsystem.strings.doubtText
import com.krishinirnay.core.designsystem.strings.pumpCommandFailed
import com.krishinirnay.core.designsystem.strings.pumpConfirmTitle
import com.krishinirnay.core.designsystem.strings.pumpOpen
import com.krishinirnay.core.designsystem.strings.pumpSafetyLine
import com.krishinirnay.core.designsystem.strings.pumpStateText
import com.krishinirnay.core.designsystem.strings.pumpTitle
import com.krishinirnay.core.designsystem.strings.pumpTurnOff
import com.krishinirnay.core.designsystem.strings.pumpTurnOn
import com.krishinirnay.core.designsystem.strings.pumpWhenPowerReturns
import com.krishinirnay.core.designsystem.strings.waitText
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.pump.PumpLinkState
import com.krishinirnay.core.pump.PumpRules
import com.krishinirnay.core.pump.PumpView
import com.krishinirnay.core.pump.WaitReason
import com.krishinirnay.feature.field.CardHead

/** Dashboard: what the pump does now, and the one button that matters. */
@Composable
fun PumpCard(onOpen: () -> Unit, viewModel: PumpViewModel = hiltViewModel()) {
    val view = viewModel.view.collectAsStateWithLifecycle().value ?: return
    KnCard(Modifier.fillMaxWidth()) {
        PumpControls(view, viewModel)
        KnButton(LocalAppStrings.current.pumpOpen, onOpen, Modifier.fillMaxWidth(), KnButtonStyle.Text, icon = Icons.Rounded.Settings)
    }
}

/** State in words, ON or OFF, and "when power returns". Shared by the dashboard card and the pump screen. */
@Composable
fun PumpControls(view: PumpView, viewModel: PumpViewModel) {
    val s = LocalAppStrings.current
    val order by viewModel.order.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val pump = view.status
    val ready = view.link.state == PumpLinkState.READY
    val silent = PumpRules.isSilent(pump, now)
    val text = listOfNotNull(s.pumpStateText(view, now), view.waiting?.let(s::waitText)).joinToString(" ")
    /** Null = closed, otherwise whether the pump should wait for power. */
    var confirm by rememberSaveable { mutableStateOf<Boolean?>(null) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardHead(
            Icons.Rounded.PowerSettingsNew, s.pumpTitle, text,
            tint = if (pump.running && !silent) KrishiTheme.colors.riskLow else KrishiTheme.colors.info,
            status = when {
                !ready || silent -> DataSourceStatus.UNAVAILABLE
                view.demo -> DataSourceStatus.MOCK
                else -> DataSourceStatus.LIVE
            },
        )
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (ready && pump.commandOn) {
            // Never asks twice: stopping must always be one tap.
            BigButton(s.pumpTurnOff, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError, enabled = !order.sending, viewModel::turnOff)
        } else if (ready) {
            BigButton(
                s.pumpTurnOn, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary,
                enabled = !order.sending && !silent && pump.hasPower != false, { confirm = false },
            )
            if (silent || pump.hasPower == false) {
                KnButton(
                    s.pumpWhenPowerReturns, { confirm = true }, Modifier.fillMaxWidth(), KnButtonStyle.Secondary,
                    enabled = !order.sending, icon = Icons.Rounded.Schedule,
                )
            }
        }
        if (order.failed) Text(s.pumpCommandFailed, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }

    confirm?.let { whenPowerReturns ->
        PumpConfirmDialog(
            title = s.pumpConfirmTitle,
            confirmLabel = if (whenPowerReturns) s.pumpWhenPowerReturns else s.pumpTurnOn,
            doubts = PumpRules.doubts(view.field),
            onConfirm = { confirm = null; viewModel.turnOn(whenPowerReturns) },
            onDismiss = { confirm = null },
        )
    }
}

/** Asks once before water starts to flow, and says what speaks against it today. */
@Composable
fun PumpConfirmDialog(title: String, confirmLabel: String, doubts: List<WaitReason>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val s = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                doubts.forEach { Text(s.doubtText(it), style = MaterialTheme.typography.bodyLarge, color = KrishiTheme.colors.riskHigh) }
                Text(s.pumpSafetyLine, style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = { KnButton(confirmLabel, onConfirm) },
        dismissButton = { KnButton(s.cancel, onDismiss, style = KnButtonStyle.Text) },
    )
}

@Composable
private fun BigButton(text: String, container: Color, content: Color, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 72.dp), enabled, MaterialTheme.shapes.large,
        ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
    ) {
        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null)
        Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}
