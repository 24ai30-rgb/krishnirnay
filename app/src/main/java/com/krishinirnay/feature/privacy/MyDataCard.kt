package com.krishinirnay.feature.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.common.shareFile
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.cancel
import com.krishinirnay.core.designsystem.strings.deleteFailed
import com.krishinirnay.core.designsystem.strings.deleteMyData
import com.krishinirnay.core.designsystem.strings.deleteWarning
import com.krishinirnay.core.designsystem.strings.downloadMyData
import com.krishinirnay.core.designsystem.strings.feedbackAsTable
import com.krishinirnay.core.designsystem.strings.working
import com.krishinirnay.core.privacy.PrivacyChoices

/** Settings: the same switches as on the first screen, plus download and delete. */
@Composable
fun MyDataCard(viewModel: PrivacyViewModel = hiltViewModel()) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val choices = viewModel.choices.collectAsStateWithLifecycle().value ?: PrivacyChoices()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val deleteFailed by viewModel.deleteFailed.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }

    KnCard(Modifier.fillMaxWidth()) {
        OptIns(choices, viewModel::change)
        Spacer(Modifier.size(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KnButton(
                if (busy) s.working else s.downloadMyData, { viewModel.exportAll { context.shareFile(it, "application/json") } },
                Modifier.fillMaxWidth(), KnButtonStyle.Secondary, enabled = !busy, icon = Icons.Rounded.Download,
            )
            KnButton(
                s.feedbackAsTable, { viewModel.exportFeedback { context.shareFile(it, "text/csv") } },
                Modifier.fillMaxWidth(), KnButtonStyle.Secondary, enabled = !busy, icon = Icons.Rounded.TableChart,
            )
            KnButton(s.deleteMyData, { confirm = true }, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, enabled = !busy, icon = Icons.Rounded.Delete)
            if (deleteFailed) Text(s.deleteFailed, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(s.deleteMyData) },
            text = { Text(s.deleteWarning, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { KnButton(s.deleteMyData, { confirm = false; viewModel.deleteAll() }, icon = Icons.Rounded.Delete) },
            dismissButton = { KnButton(s.cancel, { confirm = false }, style = KnButtonStyle.Text) },
        )
    }
}
