package com.krishinirnay.feature.server

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.krishinirnay.BuildConfig
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.repository.WeatherRepository
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.serverStartingText
import com.krishinirnay.core.designsystem.strings.serverUnreachableText
import com.krishinirnay.core.network.ServerState
import com.krishinirnay.core.network.ServerStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ServerBannerViewModel @Inject constructor(
    private val server: ServerStatus,
    settings: SettingsRepository,
    weather: WeatherRepository,
    market: MarketRepository,
) : ViewModel() {
    /**
     * Null = nothing to say: the server answers, or none is needed. Only an online server sleeps and has to be waited
     * for; a laptop one is optional, the phone does the work itself then.
     */
    val state: StateFlow<ServerState?> = combine(server.state, settings.appMode) { state, mode ->
        state.takeIf { ONLINE_SERVER && mode == AppMode.LIVE && (it == ServerState.STARTING || it == ServerState.UNREACHABLE) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            var missed = false
            server.state.collect {
                // Weather and prices were asked for while the server slept: ask again now that it is awake.
                if (it == ServerState.READY && missed) {
                    launch { weather.refresh() }
                    launch { market.refresh() }
                }
                missed = it == ServerState.STARTING || it == ServerState.UNREACHABLE || (missed && it != ServerState.READY)
            }
        }
    }

    fun retry() = server.wake()

    private companion object {
        val ONLINE_SERVER = BuildConfig.SERVER_BASE_URL.startsWith("https")
    }
}

@Composable
fun ServerBanner(modifier: Modifier = Modifier, viewModel: ServerBannerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = LocalAppStrings.current
    val shown = state ?: return
    val starting = shown == ServerState.STARTING
    KnCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (starting) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(12.dp))
            Text(
                if (starting) s.serverStartingText else s.serverUnreachableText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        if (!starting) KnButton(s.actionRetry, viewModel::retry, Modifier.fillMaxWidth(), KnButtonStyle.Text, icon = Icons.Rounded.Refresh)
    }
}
