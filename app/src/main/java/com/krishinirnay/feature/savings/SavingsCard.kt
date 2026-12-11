package com.krishinirnay.feature.savings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.MonthBars
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.monthName
import com.krishinirnay.core.designsystem.strings.openFarmSetup
import com.krishinirnay.core.designsystem.strings.savedText
import com.krishinirnay.core.designsystem.strings.savedThisMonth
import com.krishinirnay.core.designsystem.strings.savingsChartTitle
import com.krishinirnay.core.designsystem.strings.savingsHow
import com.krishinirnay.core.designsystem.strings.savingsNeedsSetup
import com.krishinirnay.core.designsystem.strings.savingsNone
import com.krishinirnay.core.designsystem.strings.savingsTitle
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.savings.SavingsRepository
import com.krishinirnay.core.savings.SavingsState
import com.krishinirnay.feature.field.CardHead
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.format.TextStyle
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class SavingsViewModel @Inject constructor(savings: SavingsRepository) : ViewModel() {
    val state: StateFlow<SavingsState?> = savings.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Dashboard: "This month you saved X litres of water and Rs Y". */
@Composable
fun SavingsCard(onOpenFarmSetup: () -> Unit, onOpenInsights: () -> Unit, viewModel: SavingsViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value ?: return
    val s = LocalAppStrings.current
    val ready = state as? SavingsState.Ready
    val text = ready?.let { s.savedThisMonth(it.thisMonth) } ?: s.savingsNeedsSetup
    KnCard(Modifier.fillMaxWidth(), onClick = onOpenInsights.takeIf { ready != null }) {
        CardHead(Icons.Rounded.Savings, s.savingsTitle, text, tint = KrishiTheme.colors.riskLow, status = ready?.let { DataSourceStatus.ESTIMATED }, demo = ready?.demo == true)
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        if (ready == null) {
            Spacer(Modifier.size(10.dp))
            KnButton(s.openFarmSetup, onOpenFarmSetup, Modifier.fillMaxWidth(), icon = Icons.Rounded.Agriculture)
        }
    }
}

/** Insights screen: the last six months. Tap a bar to read it. */
@Composable
fun SavingsChartCard(viewModel: SavingsViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value as? SavingsState.Ready ?: return
    val s = LocalAppStrings.current
    var picked by rememberSaveable { mutableIntStateOf(state.months.lastIndex) }
    val spoken = state.months.map { (month, saved) -> "${s.monthName(month, TextStyle.FULL)}: ${s.savedText(saved) ?: "0"}" }
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(Icons.Rounded.Savings, s.savingsChartTitle, "${s.savingsChartTitle}. ${spoken.joinToString(". ")}", status = DataSourceStatus.ESTIMATED, demo = state.demo)
        if (state.months.all { it.saved.hours <= 0f }) {
            Text(s.savingsNone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        } else {
            Text(spoken[picked], style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.size(8.dp))
            // Water, money and hours are the same bar at another scale, so one chart is enough.
            MonthBars(
                values = state.months.map { it.saved.hours },
                labels = state.months.map { s.monthName(it.month) },
                spoken = spoken,
                picked = picked,
                onPick = { picked = it },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(s.savingsHow, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
