package com.krishinirnay.feature.irrigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.common.toRelativeLabel
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.network.dto.IrrigationCommandDto
import com.krishinirnay.core.network.dto.IrrigationDeviceDto
import com.krishinirnay.core.network.dto.IrrigationEventDto
import java.time.Instant
import kotlin.math.roundToInt

/**
 * Pump control for the ESP32 irrigation controller (firmware/krishinirnay_irrigation).
 * Every safety rule — max runtime, cooldown, sensor faults, AUTO hysteresis —
 * runs on the ESP32; this screen only shows what it reports and sends commands.
 * Texts come from [AppStrings] (EN/HI/MR); messages the ESP32/server write
 * themselves (fault details, activity log) stay as sent.
 */
@Composable
fun IrrigationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IrrigationViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val s = LocalAppStrings.current
    val device = ui.device

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = s.irrigationTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ConnectionBanner(ui, s) }
            item {
                // Never disabled: even when it can't reach the ESP32, pressing it
                // explains how to stop the pump by hand.
                Button(
                    onClick = viewModel::emergencyStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                ) {
                    Text(s.irrigationEmergencyStop, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            item { CommandFeedback(ui, s) }
            // Always shown, so the Manual/Automatic controls are visible before the
            // ESP32 connects; they stay disabled until it does (nothing could confirm them).
            item { SoilCard(device, s) }
            item { PumpCard(ui, device, ui.state?.last_pump_on_at, s, viewModel) }
            item { SettingsCard(device, ui.settingsEnabled, s, viewModel::saveSettings) }
            item { CalibrationCard(device, ui.settingsEnabled, s, viewModel::calibrateDry, viewModel::calibrateWet) }
            val events = ui.state?.events.orEmpty()
            if (events.isNotEmpty()) {
                item { SectionHeader(s.irrigationActivity) }
                items(events) { event -> EventRow(event, s) }
            }
        }
    }
}

@Composable
private fun ConnectionBanner(ui: IrrigationUiState, s: AppStrings) {
    val device = ui.device
    val (text, isProblem) = when {
        ui.serverUnreachable -> s.irrigationErrUnreachable to true
        ui.loading -> s.irrigationConnecting to false
        device == null -> s.irrigationNotConnected to true
        !device.online -> s.irrigationOfflineTemplate.format(device.last_seen_s.roundToInt()) to true
        else -> s.irrigationConnected to false
    }
    val color = if (isProblem) MaterialTheme.colorScheme.error else KrishiTheme.colors.riskLow
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.size(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CommandFeedback(ui: IrrigationUiState, s: AppStrings) {
    val error = ui.commandError
    val command = ui.state?.command
    val (text, isProblem) = when {
        error != null -> error.text(s) to true
        ui.sending -> s.irrigationSending to false
        command == null -> return
        command.state == "pending" -> s.irrigationWaitingTemplate.format(command.label(s)) to false
        command.state == "acked" -> s.irrigationConfirmedTemplate.format(command.label(s)) to false
        command.state == "rejected" ->
            s.irrigationRefusedTemplate.format(command.label(s), command.result.orEmpty().removePrefix("rejected: ")) to true
        else -> s.irrigationNotConfirmedTemplate.format(command.label(s)) to true
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun IrrigationError.text(s: AppStrings): String = when (this) {
    IrrigationError.Unreachable -> s.irrigationErrUnreachable
    IrrigationError.Esp32Offline -> s.irrigationErrEsp32Offline
    is IrrigationError.InvalidSettings -> when (problem) {
        SettingsProblem.MISSING -> s.irrigationErrFillAll
        SettingsProblem.PERCENT_RANGE -> s.irrigationErrPctRange
        SettingsProblem.ORDER -> s.irrigationErrOrder
        SettingsProblem.RUNTIME_RANGE -> s.irrigationErrRuntime
        SettingsProblem.COOLDOWN_RANGE -> s.irrigationErrCooldown
    }
    is IrrigationError.Server -> message ?: s.irrigationErrServerTemplate.format(httpCode)
}

private fun IrrigationCommandDto.label(s: AppStrings): String = when (action) {
    "pump_on" -> s.irrigationCmdPumpOn
    "pump_off" -> s.irrigationCmdPumpOff
    "stop" -> s.irrigationCmdStop
    "set_mode" -> s.irrigationCmdMode
    "set_config" -> s.irrigationCmdSettings
    "calibrate_dry" -> s.irrigationCmdCalDry
    "calibrate_wet" -> s.irrigationCmdCalWet
    else -> action
}

@Composable
private fun SoilCard(device: IrrigationDeviceDto?, s: AppStrings) {
    val c = KrishiTheme.colors
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text(s.soilMoisture, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                device?.moisture_pct?.let { "${it.roundToInt()}%" } ?: "—",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(12.dp))
            when (device?.soil_status) {
                "DRY" -> Pill(s.irrigationSoilDry, c.riskHigh)
                "NEEDS WATER" -> Pill(s.irrigationSoilNeedsWater, c.riskMedium)
                "MOIST" -> Pill(s.irrigationSoilMoist, c.riskLow)
            }
        }
        Text(s.irrigationRawTemplate.format(device?.raw?.toString() ?: "—"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (device == null) {
            Text(s.irrigationReadingsPending, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (!device.online) {
            Text(s.irrigationLastKnown, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        device?.sensor_fault?.let {
            Spacer(Modifier.size(6.dp))
            Text(s.irrigationSensorFaultTemplate.format(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (device != null && !device.calibrated && device.sensor_fault == null) {
            Spacer(Modifier.size(6.dp))
            Text(s.irrigationNotCalibrated, style = MaterialTheme.typography.bodyMedium, color = c.riskMedium)
        }
    }
}

@Composable
private fun PumpCard(
    ui: IrrigationUiState,
    device: IrrigationDeviceDto?,
    lastPumpOnAt: Double?,
    s: AppStrings,
    viewModel: IrrigationViewModel,
) {
    val isAuto = device?.mode == "AUTO"
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.irrigationPump, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (device != null) Pill(if (isAuto) s.irrigationModeAuto else s.irrigationModeManual, MaterialTheme.colorScheme.primary)
        }
        Text(
            when { device == null -> "—"; device.pump_on -> s.irrigationOn; else -> s.irrigationOff },
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = if (device?.pump_on == true) KrishiTheme.colors.info else MaterialTheme.colorScheme.onSurface,
        )
        val detail = when {
            device == null -> s.irrigationPumpPending
            device.pump_on ->
                s.irrigationRunningTemplate.format(device.pump_on_for_s.roundToInt(), device.pump_reason ?: "?", device.max_runtime_s)
            lastPumpOnAt == null -> s.irrigationNotWatered
            else -> s.irrigationLastWateredTemplate.format(Instant.ofEpochMilli((lastPumpOnAt * 1000).toLong()).toRelativeLabel(s)) +
                (device.last_run_s?.let { s.irrigationLastRunTemplate.format(it, device.last_stop_reason ?: "?") } ?: "")
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (device != null && !device.pump_on && device.cooldown_left_s > 0) {
            Text(s.irrigationCooldownTemplate.format(device.cooldown_left_s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.irrigationAutoMode, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    device?.let { s.irrigationAutoRangeTemplate.format(it.dry_threshold.clean(), it.target_threshold.clean()) }
                        ?: s.irrigationAutoGeneric,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // Shows the mode the ESP32 reports; flips only after it confirms.
            Switch(checked = isAuto, onCheckedChange = viewModel::setAutoMode, enabled = ui.settingsEnabled)
        }

        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // heightIn, not height: with a large phone font the label wraps instead of being clipped.
            Button(
                onClick = viewModel::pumpOn,
                enabled = ui.manualControlsEnabled,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text(s.irrigationCmdPumpOn, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            OutlinedButton(
                onClick = viewModel::pumpOff,
                enabled = ui.manualControlsEnabled,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text(s.irrigationCmdPumpOff, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        if (!ui.online) {
            Text(s.irrigationControlsLocked, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (isAuto) {
            Text(s.irrigationManualOffInAuto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsCard(device: IrrigationDeviceDto?, enabled: Boolean, s: AppStrings, onSave: (String, String, String, String) -> Unit) {
    // Keyed on the ESP32's value: typing survives polling; a confirmed save refreshes the box.
    // Empty until the ESP32 reports its own saved settings — never a guessed default.
    var dry by rememberSaveable(device?.dry_threshold) { mutableStateOf(device?.dry_threshold?.clean().orEmpty()) }
    var target by rememberSaveable(device?.target_threshold) { mutableStateOf(device?.target_threshold?.clean().orEmpty()) }
    var maxRun by rememberSaveable(device?.max_runtime_s) { mutableStateOf(device?.max_runtime_s?.toString().orEmpty()) }
    var cooldown by rememberSaveable(device?.cooldown_s) { mutableStateOf(device?.cooldown_s?.toString().orEmpty()) }

    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text(s.irrigationSettingsTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(s.irrigationSettingsNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NumberField(s.irrigationStartBelow, dry) { dry = it }
        NumberField(s.irrigationStopAt, target) { target = it }
        NumberField(s.irrigationMaxRun, maxRun) { maxRun = it }
        NumberField(s.irrigationCooldownField, cooldown) { cooldown = it }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = { onSave(dry, target, maxRun, cooldown) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(s.irrigationSaveSettings)
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun CalibrationCard(device: IrrigationDeviceDto?, enabled: Boolean, s: AppStrings, onDry: () -> Unit, onWet: () -> Unit) {
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text(s.irrigationCalibrationTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            s.irrigationCalibrationStepsTemplate.format(device?.raw?.toString() ?: "—"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            s.irrigationCalibrationSavedTemplate.format(
                device?.cal_dry?.toString() ?: s.irrigationNotSet,
                device?.cal_wet?.toString() ?: s.irrigationNotSet,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onDry, enabled = enabled, modifier = Modifier.weight(1f)) { Text(s.irrigationSaveDry) }
            OutlinedButton(onClick = onWet, enabled = enabled, modifier = Modifier.weight(1f)) { Text(s.irrigationSaveWet) }
        }
    }
}

@Composable
private fun EventRow(event: IrrigationEventDto, s: AppStrings) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            Instant.ofEpochMilli((event.ts * 1000).toLong()).toRelativeLabel(s),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp),
        )
        Text(
            event.message,
            style = MaterialTheme.typography.bodySmall,
            color = if (event.warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.15f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun Double.clean(): String = if (this % 1.0 == 0.0) toInt().toString() else toString()
