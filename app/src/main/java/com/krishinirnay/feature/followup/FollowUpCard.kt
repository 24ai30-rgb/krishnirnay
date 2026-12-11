package com.krishinirnay.feature.followup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.answerText
import com.krishinirnay.core.designsystem.strings.didItWork
import com.krishinirnay.core.designsystem.strings.followUpText
import com.krishinirnay.core.followup.FollowUp
import com.krishinirnay.core.followup.FollowUpAnswer
import com.krishinirnay.core.followup.FollowUpRepository
import com.krishinirnay.feature.field.CardHead
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class FollowUpViewModel @Inject constructor(private val followUps: FollowUpRepository) : ViewModel() {
    val next: StateFlow<FollowUp?> = followUps.due.map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun answer(item: FollowUp, answer: FollowUpAnswer) {
        viewModelScope.launch { followUps.answer(item.decisionId, answer) }
    }
}

/** The same question as the notification, for farmers who do not use notifications. One at a time. */
@Composable
fun FollowUpCard(viewModel: FollowUpViewModel = hiltViewModel()) {
    val item = viewModel.next.collectAsStateWithLifecycle().value ?: return
    val s = LocalAppStrings.current
    val text = s.followUpText(item)
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(Icons.AutoMirrored.Rounded.Help, s.didItWork, "$text ${s.didItWork}", status = DataSourceStatus.MOCK.takeIf { item.demo })
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FollowUpAnswer.entries.forEach { answer ->
                KnButton(
                    s.answerText(answer), { viewModel.answer(item, answer) }, Modifier.fillMaxWidth(),
                    if (answer == FollowUpAnswer.WORKED) KnButtonStyle.Primary else KnButtonStyle.Secondary,
                    icon = when (answer) {
                        FollowUpAnswer.WORKED -> Icons.Rounded.ThumbUp
                        FollowUpAnswer.NO_CHANGE -> Icons.Rounded.Remove
                        FollowUpAnswer.NOT_DONE -> Icons.Rounded.Close
                    },
                )
            }
        }
    }
}
