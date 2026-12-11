package com.krishinirnay.core.network

import android.content.Context
import android.net.ConnectivityManager
import com.krishinirnay.core.common.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET

interface HealthApiService {
    @GET("health")
    suspend fun health(): Response<ResponseBody>
}

enum class ServerState { CHECKING, STARTING, READY, UNREACHABLE }

/**
 * Wakes the server when the app opens. A free host sleeps when unused and needs up to a minute to start; until then
 * the app shows saved and on-phone results, and says so.
 */
@Singleton
class ServerStatus internal constructor(
    private val scope: CoroutineScope,
    private val api: HealthApiService,
    private val hasNetwork: () -> Boolean,
) {
    @Inject constructor(@ApplicationContext context: Context, @ApplicationScope scope: CoroutineScope, api: HealthApiService) :
        this(scope, api, { context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null })

    private val _state = MutableStateFlow(ServerState.CHECKING)
    val state: StateFlow<ServerState> = _state.asStateFlow()
    private var job: Job? = null

    @Synchronized
    fun wake() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = ServerState.CHECKING
            if (!hasNetwork()) {
                _state.value = ServerState.UNREACHABLE
                return@launch
            }
            val ready = withTimeoutOrNull(GIVE_UP_AFTER_MS) {
                coroutineScope {
                    val slow = launch {
                        delay(SAY_SO_AFTER_MS)
                        _state.value = ServerState.STARTING
                    }
                    while (runCatching { !api.health().isSuccessful }.getOrDefault(true)) delay(RETRY_AFTER_MS)
                    slow.cancel()
                }
            } != null
            _state.value = if (ready) ServerState.READY else ServerState.UNREACHABLE
        }
    }

    private companion object {
        const val SAY_SO_AFTER_MS = 2_000L
        const val RETRY_AFTER_MS = 3_000L
        const val GIVE_UP_AFTER_MS = 90_000L
    }
}
