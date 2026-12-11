package com.krishinirnay.feature.crophealth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.designsystem.components.KnTopBar
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.designsystem.strings.diseaseStep
import com.krishinirnay.core.designsystem.strings.otherCrop
import com.krishinirnay.core.designsystem.strings.scanLeafHint
import com.krishinirnay.core.designsystem.strings.scanLeafTitle
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.network.PhotoRejection
import com.krishinirnay.feature.howitworks.HowItWorksDialog

@Composable
fun CropHealthScreen(
    onNavigateToOfflineMode: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CropHealthViewModel = hiltViewModel(),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val s = LocalAppStrings.current
    var showHowItWorks by remember { mutableStateOf(false) }
    if (showHowItWorks) HowItWorksDialog(onDismiss = { showHowItWorks = false })

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            KnTopBar(
                title = s.diseaseDetectionTitle,
                isOnline = true,
                onSyncChipClick = onNavigateToOfflineMode,
                onHelpClick = { showHowItWorks = true },
                onSettingsClick = onNavigateToSettings,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "crop") { CropPicker(ui, viewModel::onCropSelected, viewModel::onOtherCrop) }
            if (ui.uncoveredCrop != null) {
                item(key = "uncovered") { NotSureCard(PhotoRejectedException(PhotoRejection.CROP_NOT_COVERED), nameOf = { it }) }
            }
            item(key = "photo") {
                ScanPhotoCard(
                    Icons.Rounded.Spa, s.scanLeafTitle, s.scanLeafHint, ui.previewUri, viewModel::onImageSelected,
                    blockedBecause = s.scanChooseCropFirst.takeIf { ui.crop == null },
                )
            }
            val demo = ui.result?.modelVersion == DEMO_MODEL || (ui.demoMode && ui.previewUri == null)
            when {
                ui.isScanning -> item(key = "scanning") { ScanningCard() }
                ui.rejection != null -> item(key = "unsure") { NotSureCard(ui.rejection!!, { diseaseName(it) }, demo) }
                ui.error != null -> item(key = "error") { ScanErrorCard(ui.error!!, ui.technicalDetail, viewModel::retry) }
                ui.result != null -> item(key = "result") {
                    val result = ui.result!!
                    val healthy = result.riskLevel == RiskLevel.LOW
                    ScanResultCard(
                        if (healthy) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                        s.diseaseName(result.displayName), result.confidence, demo, healthy, s.diseaseStep(result.riskLevel),
                    )
                }
            }
            if (ui.demoMode) item(key = "demo") { DemoAnswers(viewModel::showDemo) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CropPicker(ui: CropHealthUiState, onSelect: (ScanCrop) -> Unit, onOther: () -> Unit) {
    val s = LocalAppStrings.current
    Column {
        Text(s.scanWhichCrop, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Text(s.scanCropHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScanCrop.entries.forEach { crop ->
                FilterChip(crop == ui.crop, { onSelect(crop) }, { Text(crop.label(s)) }, Modifier.heightIn(min = 48.dp))
            }
            FilterChip(ui.uncoveredCrop != null, onOther, { Text(ui.uncoveredCrop?.ifBlank { null } ?: s.otherCrop) }, Modifier.heightIn(min = 48.dp))
        }
    }
}
