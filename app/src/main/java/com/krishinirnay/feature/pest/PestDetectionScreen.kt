package com.krishinirnay.feature.pest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.noPestFound
import com.krishinirnay.core.designsystem.strings.pestName
import com.krishinirnay.core.designsystem.strings.pestStep
import com.krishinirnay.core.designsystem.strings.scanPestHint
import com.krishinirnay.core.designsystem.strings.scanPestTitle
import com.krishinirnay.feature.crophealth.DEMO_MODEL
import com.krishinirnay.feature.crophealth.DemoAnswers
import com.krishinirnay.feature.crophealth.NotSureCard
import com.krishinirnay.feature.crophealth.ScanErrorCard
import com.krishinirnay.feature.crophealth.ScanPhotoCard
import com.krishinirnay.feature.crophealth.ScanResultCard
import com.krishinirnay.feature.crophealth.ScanningCard

@Composable
fun PestDetectionScreen(onBack: () -> Unit, viewModel: PestDetectionViewModel = hiltViewModel()) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val s = LocalAppStrings.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = s.scanPestTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "photo") { ScanPhotoCard(Icons.Rounded.BugReport, s.scanPestTitle, s.scanPestHint, ui.photo, viewModel::onPhoto) }
            when {
                ui.isScanning -> item(key = "scanning") { ScanningCard() }
                ui.rejection != null -> item(key = "unsure") { NotSureCard(ui.rejection!!, { pestName(it) }, demo = ui.photo == null) }
                ui.error != null -> item(key = "error") { ScanErrorCard(ui.error!!, null, viewModel::retry) }
                ui.result != null -> item(key = "result") {
                    val result = ui.result!!
                    val name = result.label?.takeIf { result.detected }?.let { s.pestName(it) }
                    ScanResultCard(
                        if (name == null) Icons.Rounded.CheckCircle else Icons.Rounded.BugReport,
                        name ?: s.noPestFound, result.confidence.takeIf { name != null }, result.modelVersion == DEMO_MODEL,
                        healthy = name == null, nextStep = s.pestStep(name != null),
                    )
                }
            }
            if (ui.demoMode) item(key = "demo") { DemoAnswers(viewModel::showDemo) }
        }
    }
}
