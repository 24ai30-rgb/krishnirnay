package com.krishinirnay.core.audit

import com.krishinirnay.core.common.ApplicationScope
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface AuditRepository {
    /** Newest first. */
    val events: StateFlow<List<AuditEvent>>

    /** False until the persisted history has been read once, so the UI can show a loading state. */
    val isLoaded: StateFlow<Boolean>

    /** Success only if the record was actually persisted; on failure in-memory history is left unchanged. */
    suspend fun record(event: AuditEvent): Result<Unit>
}

@Singleton
class AuditRepositoryImpl @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
    private val store: AuditStore,
) : AuditRepository {

    private val _events = MutableStateFlow<List<AuditEvent>>(emptyList())
    override val events: StateFlow<List<AuditEvent>> = _events.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    override val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val mutex = Mutex()

    // record() awaits this so an immediate write can't be overwritten by the initial read (same race
    // FeedbackRepositoryImpl guards against).
    private val initialLoad = scope.async {
        _events.value = runCatching { store.load() }.getOrDefault(emptyList()).sortedByDescending { it.createdAtMillis }
        _isLoaded.value = true
    }

    override suspend fun record(event: AuditEvent): Result<Unit> {
        initialLoad.await()
        return mutex.withLock {
            val updated = AuditRetention.trim(listOf(event) + _events.value.filterNot { it.eventId == event.eventId })
            try {
                store.save(updated)
                _events.value = updated
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
