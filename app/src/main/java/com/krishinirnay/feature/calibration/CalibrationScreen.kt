package com.krishinirnay.feature.calibration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.StatusBadge
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.calibrationDryStep
import com.krishinirnay.core.designsystem.strings.calibrationIntro
import com.krishinirnay.core.designsystem.strings.calibrationNeedsDevice
import com.krishinirnay.core.designsystem.strings.calibrationReady
import com.krishinirnay.core.designsystem.strings.calibrationRefused
import com.krishinirnay.core.designsystem.strings.calibrationTitle
import com.krishinirnay.core.designsystem.strings.calibrationWetStep
import com.krishinirnay.core.designsystem.strings.notSavedYet
import com.krishinirnay.core.designsystem.strings.saveDry
import com.krishinirnay.core.designsystem.strings.saveWet
import com.krishinirnay.core.designsystem.strings.savedValue
import com.krishinirnay.core.designsystem.strings.sensorSignal
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.feature.field.CardHead

/** Two guided steps, dry and wet, so the soil percentage means something on the farmer's own sensor and soil. */
@Composable
fun CalibrationScreen(onBack: () -> Unit, viewModel: CalibrationViewModel = hiltViewModel()) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val s = LocalAppStrings.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = s.calibrationTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(s.calibrationIntro, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.size(8.dp))
                StatusBadge(if (ui.demo) DataSourceStatus.MOCK else if (ui.connected) DataSourceStatus.LIVE else DataSourceStatus.UNAVAILABLE)
                Text(s.sensorSignal(ui.raw?.toString() ?: "—"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!ui.connected) item { Notice(Icons.Rounded.SensorsOff, s.calibrationNeedsDevice) }
            if (ui.refused) item { Notice(Icons.Rounded.SensorsOff, s.calibrationRefused) }
            item { Step(Icons.Rounded.WbSunny, s.calibrationDryStep, ui.dry, s.saveDry, ui.connected && !ui.sending && ui.raw != null, viewModel::saveDry) }
            item { Step(Icons.Rounded.WaterDrop, s.calibrationWetStep, ui.wet, s.saveWet, ui.connected && !ui.sending && ui.raw != null, viewModel::saveWet) }
            if (ui.ready) item { Notice(Icons.Rounded.CheckCircle, s.calibrationReady) }
        }
    }
}

@Composable
private fun Notice(icon: ImageVector, text: String) {
    KnCard(Modifier.fillMaxWidth()) { CardHead(icon, text, text) }
}

@Composable
private fun Step(icon: ImageVector, text: String, saved: Int?, action: String, enabled: Boolean, onClick: () -> Unit) {
    val s = LocalAppStrings.current
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(icon, text, text, tint = KrishiTheme.colors.info)
        Text(
            saved?.let { s.savedValue(it.toString()) } ?: s.notSavedYet,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        KnButton(action, onClick, Modifier.fillMaxWidth(), enabled = enabled, icon = icon)
    }
}
