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
 */
@Composable
fun IrrigationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: IrrigationViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val device = ui.device

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = "Irrigation Pump", onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ConnectionBanner(ui) }
            item {
                // Never disabled: even when it can't reach the ESP32, pressing it
                // explains how to stop the pump by hand.
                Button(
                    onClick = viewModel::emergencyStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                ) {
                    Text("EMERGENCY STOP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            item { CommandFeedback(ui) }
            // Always shown, so the Manual/Automatic controls are visible before the
            // ESP32 connects; they stay disabled until it does (nothing could confirm them).
            item { SoilCard(device) }
            item { PumpCard(ui, device, ui.state?.last_pump_on_at, strings, viewModel) }
            item { SettingsCard(device, ui.settingsEnabled, viewModel::saveSettings) }
            item { CalibrationCard(device, ui.settingsEnabled, viewModel::calibrateDry, viewModel::calibrateWet) }
            val events = ui.state?.events.orEmpty()
            if (events.isNotEmpty()) {
                item { SectionHeader("Irrigation activity") }
                items(events) { event -> EventRow(event, strings) }
            }
        }
    }
}

@Composable
private fun ConnectionBanner(ui: IrrigationUiState) {
    val device = ui.device
    val (text, isProblem) = when {
        ui.serverError != null -> ui.serverError to true
        ui.loading -> "Connecting to the server…" to false
        device == null -> "ESP32 not connected yet. Power it on and make sure it is on the same Wi-Fi as the laptop." to true
        !device.online ->
            "ESP32 offline — last report ${device.last_seen_s.roundToInt()} s ago, so commands can't reach it. " +
                "Automatic mode keeps running on the ESP32 itself. To stop the pump now, press the BOOT button " +
                "on the ESP32 or unplug the pump supply." to true
        else -> "ESP32 connected" to false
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
private fun CommandFeedback(ui: IrrigationUiState) {
    val error = ui.commandError
    val command = ui.state?.command
    val (text, isProblem) = when {
        error != null -> error to true
        ui.sending -> "Sending…" to false
        command == null -> return
        command.state == "pending" -> "Waiting for the ESP32 to confirm ${command.label()}…" to false
        command.state == "acked" -> "ESP32 confirmed: ${command.label()}" to false
        command.state == "rejected" -> "ESP32 refused ${command.label()}: ${command.result.orEmpty().removePrefix("rejected: ")}" to true
        else -> "ESP32 did not confirm ${command.label()} in time. Check its connection." to true
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun IrrigationCommandDto.label(): String = when (action) {
    "pump_on" -> "Pump ON"
    "pump_off" -> "Pump OFF"
    "stop" -> "Emergency STOP"
    "set_mode" -> "the mode change"
    "set_config" -> "the new settings"
    "calibrate_dry" -> "DRY calibration"
    "calibrate_wet" -> "WET calibration"
    else -> action
}

@Composable
private fun SoilCard(device: IrrigationDeviceDto?) {
    val c = KrishiTheme.colors
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text("Soil moisture", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                device?.moisture_pct?.let { "${it.roundToInt()}%" } ?: "—",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(12.dp))
            device?.soil_status?.let { status ->
                Pill(status, if (status == "DRY") c.riskHigh else if (status == "NEEDS WATER") c.riskMedium else c.riskLow)
            }
        }
        Text("Raw sensor value: ${device?.raw ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (device == null) {
            Text("Readings appear here once the ESP32 connects.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (!device.online) {
            Text("Last known values (ESP32 offline)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        device?.sensor_fault?.let {
            Spacer(Modifier.size(6.dp))
            Text("Sensor fault: $it. The pump is kept OFF.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (device != null && !device.calibrated && device.sensor_fault == null) {
            Spacer(Modifier.size(6.dp))
            Text(
                "Not calibrated yet. Moisture % and Automatic mode need calibration (see below).",
                style = MaterialTheme.typography.bodyMedium,
                color = c.riskMedium,
            )
        }
    }
}

@Composable
private fun PumpCard(
    ui: IrrigationUiState,
    device: IrrigationDeviceDto?,
    lastPumpOnAt: Double?,
    strings: AppStrings,
    viewModel: IrrigationViewModel,
) {
    val isAuto = device?.mode == "AUTO"
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Pump", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (device != null) Pill(if (isAuto) "AUTOMATIC" else "MANUAL", MaterialTheme.colorScheme.primary)
        }
        Text(
            when { device == null -> "—"; device.pump_on -> "ON"; else -> "OFF" },
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = if (device?.pump_on == true) KrishiTheme.colors.info else MaterialTheme.colorScheme.onSurface,
        )
        val detail = when {
            device == null -> "Pump status appears here once the ESP32 connects."
            device.pump_on ->
                "Running for ${device.pump_on_for_s.roundToInt()} s (${device.pump_reason ?: "unknown reason"}). " +
                    "Stops by itself after ${device.max_runtime_s} s at most."
            lastPumpOnAt == null -> "Not watered yet."
            else -> "Last watered " + Instant.ofEpochMilli((lastPumpOnAt * 1000).toLong()).toRelativeLabel(strings) +
                (device.last_run_s?.let { " · ran ${"%.1f".format(it)} s (${device.last_stop_reason ?: "?"})" } ?: "")
        }
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (device != null && !device.pump_on && device.cooldown_left_s > 0) {
            Text(
                "Cooldown: ${device.cooldown_left_s} s before Automatic mode can water again.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Automatic mode", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    device?.let { "Waters below ${it.dry_threshold.clean()}%, stops at ${it.target_threshold.clean()}%" }
                        ?: "Waters by itself when the soil gets dry",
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
                Text("Pump ON", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            OutlinedButton(
                onClick = viewModel::pumpOff,
                enabled = ui.manualControlsEnabled,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text("Pump OFF", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
        if (!ui.online) {
            Text(
                "Manual and Automatic controls unlock as soon as the ESP32 is connected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (isAuto) {
            Text(
                "Manual buttons are off in Automatic mode. Use EMERGENCY STOP to stop the pump now.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(device: IrrigationDeviceDto?, enabled: Boolean, onSave: (String, String, String, String) -> Unit) {
    // Keyed on the ESP32's value: typing survives polling; a confirmed save refreshes the box.
    // Empty until the ESP32 reports its own saved settings — never a guessed default.
    var dry by rememberSaveable(device?.dry_threshold) { mutableStateOf(device?.dry_threshold?.clean().orEmpty()) }
    var target by rememberSaveable(device?.target_threshold) { mutableStateOf(device?.target_threshold?.clean().orEmpty()) }
    var maxRun by rememberSaveable(device?.max_runtime_s) { mutableStateOf(device?.max_runtime_s?.toString().orEmpty()) }
    var cooldown by rememberSaveable(device?.cooldown_s) { mutableStateOf(device?.cooldown_s?.toString().orEmpty()) }

    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text("Watering settings", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "Saved on the ESP32, so they keep working without the app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        NumberField("Start watering below (%)", dry) { dry = it }
        NumberField("Stop watering at (%)", target) { target = it }
        NumberField("Max pump run time (seconds)", maxRun) { maxRun = it }
        NumberField("Cooldown between waterings (seconds)", cooldown) { cooldown = it }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = { onSave(dry, target, maxRun, cooldown) }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text("Save settings")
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
private fun CalibrationCard(device: IrrigationDeviceDto?, enabled: Boolean, onDry: () -> Unit, onWet: () -> Unit) {
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text("Sensor calibration", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "1. Put the sensor in dry soil, wait 10 seconds, tap Save as DRY.\n" +
                "2. Water that soil well, wait 10 seconds, tap Save as WET.\n" +
                "Current reading: ${device?.raw ?: "—"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Saved: DRY = ${device?.cal_dry ?: "not set"}, WET = ${device?.cal_wet ?: "not set"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onDry, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Save as DRY") }
            OutlinedButton(onClick = onWet, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Save as WET") }
        }
    }
}

@Composable
private fun EventRow(event: IrrigationEventDto, strings: AppStrings) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            Instant.ofEpochMilli((event.ts * 1000).toLong()).toRelativeLabel(strings),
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
