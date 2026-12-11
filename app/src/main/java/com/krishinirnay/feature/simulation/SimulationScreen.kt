package com.krishinirnay.feature.simulation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.demoFaultLabel
import com.krishinirnay.core.designsystem.strings.demoFaultsTitle
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.mock.SensorScenario
import com.krishinirnay.core.sensor.SensorFault

/**
 * Lets KRISHINIRNAY be demonstrated and tested end to end without physical
 * ESP32 hardware. Every button here is a genuine no-op in Live Mode — see
 * [SimulationViewModel] — never a fake LIVE reading.
 */
@Composable
fun SimulationScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SimulationViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = strings.simulationTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = strings.simulationDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!uiState.isMockModeActive) {
                item {
                    KnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = strings.simulationLiveModeWarning,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            val scenarios = listOf(
                SensorScenario.DRY_SOIL to strings.simulationDrySoil,
                SensorScenario.NORMAL_SOIL to strings.simulationNormalSoil,
                SensorScenario.WET_SOIL to strings.simulationWetSoil,
                SensorScenario.HIGH_TEMPERATURE to strings.simulationHighTemp,
                SensorScenario.LOW_TEMPERATURE to strings.simulationLowTemp,
                SensorScenario.HIGH_HUMIDITY to strings.simulationHighHumidity,
                SensorScenario.LOW_HUMIDITY to strings.simulationLowHumidity,
            )
            items(scenarios, key = { it.first.name }, contentType = { "scenario" }) { (scenario, label) ->
                Button(
                    onClick = { viewModel.applyScenario(scenario) },
                    enabled = uiState.isMockModeActive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(label)
                }
            }

            item {
                OutlinedButton(
                    onClick = viewModel::triggerIrrigation,
                    enabled = uiState.isMockModeActive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.simulationIrrigate)
                }
            }
            item {
                OutlinedButton(
                    onClick = viewModel::triggerDeviceDisconnect,
                    enabled = uiState.isMockModeActive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.simulationDisconnect)
                }
            }
            item {
                OutlinedButton(
                    onClick = viewModel::triggerDeviceReconnect,
                    enabled = uiState.isMockModeActive,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(strings.simulationReconnect)
                }
            }

            item {
                KnButton(
                    strings.tr("3 days later: \"Did it work?\"", "3 दिन बाद: \"क्या फायदा हुआ?\"", "3 दिवसांनंतर: \"फायदा झाला का?\""),
                    viewModel::threeDaysLater, Modifier.fillMaxWidth(), KnButtonStyle.Secondary,
                    enabled = uiState.isMockModeActive, icon = Icons.Rounded.Schedule,
                )
            }

            val more = listOf(
                Triple(strings.tr("Fill 6 sample months", "6 महीने का नमूना डेटा भरें", "6 महिन्यांचा नमुना डेटा भरा"), Icons.Rounded.CalendarMonth, viewModel::fillSampleMonths),
                Triple(strings.tr("Pump: power cut", "पंप: बिजली गई", "पंप: वीज गेली"), Icons.Rounded.PowerOff) { viewModel.setPower(false) },
                Triple(strings.tr("Pump: power is back", "पंप: बिजली आई", "पंप: वीज आली"), Icons.Rounded.Power) { viewModel.setPower(true) },
                Triple(strings.tr("Pump device stops answering", "पंप का उपकरण जवाब देना बंद करे", "पंपाचे उपकरण उत्तर देणे बंद करते"), Icons.Rounded.WifiOff) { viewModel.setPumpSilent(true) },
                Triple(strings.tr("Pump device answers again", "पंप का उपकरण फिर जवाब दे", "पंपाचे उपकरण पुन्हा उत्तर देते"), Icons.Rounded.Wifi) { viewModel.setPumpSilent(false) },
            )
            items(more, key = { it.first }, contentType = { "more" }) { (label, icon, action) ->
                KnButton(label, action, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, enabled = uiState.isMockModeActive, icon = icon)
            }

            item { SectionHeader(strings.demoFaultsTitle) }
            items(SensorFault.entries, key = { it.name }, contentType = { "fault" }) { fault ->
                KnButton(
                    strings.demoFaultLabel(fault), { viewModel.breakSensor(fault) }, Modifier.fillMaxWidth(),
                    KnButtonStyle.Secondary, enabled = uiState.isMockModeActive, icon = Icons.Rounded.SensorsOff,
                )
            }
        }
    }
}
