package com.krishinirnay.feature.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.HeroCard
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.RiskBadge
import com.krishinirnay.core.designsystem.components.SpeakButton
import com.krishinirnay.core.designsystem.motion.enterStagger
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.aiRephrasedNote
import com.krishinirnay.core.designsystem.strings.confidenceText
import com.krishinirnay.core.designsystem.strings.insightsTitle
import com.krishinirnay.core.designsystem.strings.insightsWhyLabel
import com.krishinirnay.core.designsystem.strings.secondOpinionNote
import com.krishinirnay.core.designsystem.strings.secondOpinionText
import com.krishinirnay.core.designsystem.strings.secondOpinionTitle
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.designsystem.strings.tryWhatIf
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.explain.DecisionExplainer
import com.krishinirnay.feature.field.CardHead
import com.krishinirnay.feature.savings.SavingsChartCard

@Composable
fun AiInsightsScreen(
    onBack: () -> Unit,
    onNavigateToWhatIf: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiInsightsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    val decision = uiState.decision
    val explanation = decision?.let { DecisionExplainer.explain(it, strings) } ?: listOf(strings.dashboardGatheringReading)

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = strings.insightsTitle, onBack = onBack) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "hero") {
                HeroCard(modifier = Modifier.enterStagger(0)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RiskBadge(level = decision?.overallRisk ?: RiskLevel.UNKNOWN)
                        Spacer(Modifier.size(10.dp))
                        Text(
                            text = strings.confidenceText(((decision?.confidence ?: 0f) * 100).toInt()),
                            style = MaterialTheme.typography.labelLarge,
                            color = KrishiTheme.colors.lime,
                            modifier = Modifier.weight(1f),
                        )
                        SpeakButton(explanation.joinToString(" "), tint = Color.White)
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(explanation.first(), style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Spacer(Modifier.size(6.dp))
                    explanation.drop(1).forEach {
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.95f))
                    }
                }
            }
            item(key = "why") {
                KnCard(modifier = Modifier.fillMaxWidth().enterStagger(1)) {
                    Text(strings.insightsWhyLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(10.dp))
                    decision?.reasons.orEmpty().forEach { reason ->
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(bottom = 8.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp).padding(top = 2.dp),
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(strings.textFor(reason), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            uiState.polishedText?.let { polished ->
                item(key = "ai") {
                    KnCard(modifier = Modifier.fillMaxWidth()) {
                        CardHead(Icons.Rounded.AutoAwesome, strings.aiRephrasedNote, polished)
                        Text(polished, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            uiState.secondOpinion?.let { opinion ->
                item(key = "opinion") {
                    val text = strings.secondOpinionText(opinion)
                    KnCard(modifier = Modifier.fillMaxWidth()) {
                        CardHead(Icons.Rounded.Memory, strings.secondOpinionTitle, "$text ${strings.secondOpinionNote}", status = DataSourceStatus.ESTIMATED)
                        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.size(4.dp))
                        Text(strings.secondOpinionNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(key = "savings") { SavingsChartCard() }
            item(key = "whatif") {
                KnButton(
                    text = strings.tryWhatIf,
                    onClick = onNavigateToWhatIf,
                    icon = Icons.Rounded.WaterDrop,
                    modifier = Modifier.fillMaxWidth().enterStagger(2),
                )
            }
        }
    }
}
