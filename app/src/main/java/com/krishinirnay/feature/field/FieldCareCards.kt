package com.krishinirnay.feature.field

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.SpeakButton
import com.krishinirnay.core.designsystem.components.StatusBadge
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.estimateText
import com.krishinirnay.core.designsystem.strings.missingFactText
import com.krishinirnay.core.designsystem.strings.noSensorTitle
import com.krishinirnay.core.designsystem.strings.openFarmSetup
import com.krishinirnay.core.designsystem.strings.sensorProblemText
import com.krishinirnay.core.designsystem.strings.sensorProblemTitle
import com.krishinirnay.core.designsystem.strings.setDryAndWet
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.designsystem.strings.wateredToday
import com.krishinirnay.core.designsystem.strings.wateredTodaySaved
import com.krishinirnay.core.designsystem.strings.whatToCheck
import com.krishinirnay.core.designsystem.strings.whatToCheckLabel
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.sensor.SensorFault
import com.krishinirnay.core.sensor.SensorKind
import com.krishinirnay.core.waterbalance.MissingFact

/** Icon + title + badges + speaker: the same head on every card. [demo] adds "Demo data" next to the real [status]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardHead(icon: ImageVector, title: String, spoken: String, tint: Color = MaterialTheme.colorScheme.primary, status: DataSourceStatus? = null, demo: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (demo || status != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (demo && status != DataSourceStatus.MOCK) StatusBadge(DataSourceStatus.MOCK)
                status?.let { StatusBadge(it) }
            }
        }
        SpeakButton(spoken)
    }
}

/** "Sensor problem" with what to check, and the help for a farm without a sensor. Draws nothing when all is well. */
@Composable
fun FieldCareCards(
    onOpenFarmSetup: () -> Unit,
    onOpenCalibration: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FieldCareViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    if (ui.problems.isEmpty() && !ui.noSensor) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (ui.problems.isNotEmpty()) SensorProblemCard(ui, onOpenCalibration)
        if (ui.noSensor) NoSensorCard(ui, onOpenFarmSetup, viewModel::wateredToday)
    }
}

@Composable
private fun SensorProblemCard(ui: FieldCareUiState, onOpenCalibration: () -> Unit) {
    val s = LocalAppStrings.current
    val lines = ui.problems.flatMap { listOf(s.sensorProblemText(it) + s.tr(".", "।", "."), s.whatToCheckLabel + ": " + s.whatToCheck(it)) }
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(Icons.Rounded.SensorsOff, s.sensorProblemTitle, lines.joinToString(" "), tint = KrishiTheme.colors.riskHigh)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
        if (ui.problems.any { it.sensor == SensorKind.SOIL_MOISTURE && it.fault == SensorFault.OUT_OF_RANGE }) {
            Spacer(Modifier.size(8.dp))
            KnButton(s.setDryAndWet, onOpenCalibration, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, icon = Icons.Rounded.Build)
        }
    }
}

@Composable
private fun NoSensorCard(ui: FieldCareUiState, onOpenFarmSetup: () -> Unit, onWatered: () -> Unit) {
    val s = LocalAppStrings.current
    val text = ui.estimatedPct?.let(s::estimateText) ?: ui.missing?.let { s.missingFactText(it, ui.cropKnown) } ?: return
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(
            Icons.Rounded.WaterDrop, s.noSensorTitle, text, tint = KrishiTheme.colors.info,
            status = if (ui.estimatedPct != null) DataSourceStatus.ESTIMATED else DataSourceStatus.UNAVAILABLE,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.size(10.dp))
        val farmSetupHelps = ui.missing == MissingFact.CROP_STAGE || ui.missing == MissingFact.SOIL ||
            ui.missing == MissingFact.WEATHER || (ui.missing == MissingFact.CROP && !ui.cropKnown)
        if (farmSetupHelps) {
            KnButton(s.openFarmSetup, onOpenFarmSetup, Modifier.fillMaxWidth(), icon = Icons.Rounded.Agriculture)
        } else {
            KnButton(
                text = if (ui.wateredToday) s.wateredTodaySaved else s.wateredToday,
                onClick = onWatered,
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.wateredToday,
                icon = if (ui.wateredToday) Icons.Rounded.CheckCircle else Icons.Rounded.WaterDrop,
            )
        }
    }
}
