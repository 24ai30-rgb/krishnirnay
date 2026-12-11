package com.krishinirnay.feature.offline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.common.toRelativeLabel
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.HeroCard
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.motion.enterStagger
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.fieldDeviceTitle
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.designsystem.theme.KrishiTheme

@Composable
fun OfflineModeScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OfflineModeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = strings.fieldDeviceTitle, onBack = onBack) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp)) {
            HeroCard(modifier = Modifier.enterStagger(0)) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    val statusColor = if (uiState.isOnline) KrishiTheme.colors.onLime else Color.White
                    val statusBg = if (uiState.isOnline) KrishiTheme.colors.lime else Color.White.copy(alpha = 0.18f)
                    Box(
                        modifier = Modifier.size(60.dp).background(statusBg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (uiState.isOnline) Icons.Rounded.CheckCircle else Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(
                        // This status is the ESP32's reading stream, not the phone's internet.
                        text = when {
                            uiState.isOnline -> strings.tr("Field device connected", "खेत का यंत्र जुड़ा है", "शेतातील उपकरण जोडलेले आहे")
                            uiState.lastSyncedAt == null -> strings.tr("Field device not connected", "खेत का यंत्र जुड़ा नहीं है", "शेतातील उपकरण जोडलेले नाही")
                            else -> strings.tr("Field device offline", "खेत का यंत्र बंद है", "शेतातील उपकरण बंद आहे")
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = when {
                            uiState.isOnline -> strings.tr("Live readings are coming in from your field", "आपके खेत से ताज़ी रीडिंग आ रही है", "तुमच्या शेतातून ताजे रीडिंग येत आहे")
                            uiState.lastSyncedAt == null -> strings.tr("No readings yet. Check that the device has power and Wi-Fi.", "अभी कोई रीडिंग नहीं आई। देखें कि यंत्र में बिजली और वाई-फाई है।", "अजून रीडिंग आलेले नाही. उपकरणाला वीज आणि वाय-फाय आहे का ते पहा.")
                            else -> strings.tr("Showing the last reading it sent", "उसकी भेजी आखिरी रीडिंग दिख रही है", "त्याने पाठवलेले शेवटचे रीडिंग दिसत आहे")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(Modifier.size(14.dp))

            KnCard(modifier = Modifier.fillMaxWidth().enterStagger(1)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.size(9.dp))
                    Text(
                        text = strings.tr("Last reading", "आखिरी रीडिंग", "शेवटचे रीडिंग") + ": ${uiState.lastSyncedAt?.toRelativeLabel(strings) ?: strings.timeNever}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.size(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp))
                    .padding(horizontal = 15.dp, vertical = 13.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = strings.tr(
                        "Disease scan, pest scan, AI chat, weather and market don't need the field device, so they keep working.",
                        "रोग जाँच, कीट जाँच, एआई चैट, मौसम और बाज़ार भाव को खेत के यंत्र की ज़रूरत नहीं है, वे चलते रहते हैं।",
                        "रोग तपासणी, कीड तपासणी, एआय चॅट, हवामान आणि बाजारभाव यांना शेतातील उपकरण लागत नाही, ते सुरू राहतात.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
