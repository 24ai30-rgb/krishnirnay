package com.krishinirnay.core.audit

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray

/**
 * Local, offline-first persistence for [AuditEvent]s on the app's existing DataStore (same pattern as
 * `FeedbackStore`): no new database dependency, works with no network, and DataStore does its I/O off the main
 * thread. Records are bounded — see [AuditRetention] — and decoded one element at a time so a single record from an
 * unknown/corrupt schema is skipped instead of discarding the whole history.
 */
@Singleton
class AuditStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Throws on I/O failure — callers must surface that, never report a failed write as saved. */
    suspend fun save(events: List<AuditEvent>) {
        val encoded = JsonArray(events.map { json.encodeToJsonElement(AuditEvent.serializer(), it) }).toString()
        dataStore.edit { it[KEY] = encoded }
    }

    suspend fun load(): List<AuditEvent> {
        val raw = dataStore.data.map { it[KEY] }.first() ?: return emptyList()
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrElse {
            Log.w(TAG, "audit history unreadable; starting empty")
            return emptyList()
        }
        return array.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement(AuditEvent.serializer(), element) }
                .onFailure { Log.w(TAG, "skipping unreadable audit record") }
                .getOrNull()
        }
    }

    private companion object {
        const val TAG = "AuditStore"
        val KEY = stringPreferencesKey("audit_events_v1")
    }
}

/** Bounded retention: simulations can never push real field decisions out of the history. */
object AuditRetention {
    const val MAX_FIELD_DECISIONS = 150
    const val MAX_SIMULATIONS = 50

    /** [events] must be newest-first. */
    fun trim(events: List<AuditEvent>): List<AuditEvent> {
        var decisions = 0
        var simulations = 0
        return events.filter {
            if (it.isSimulation) ++simulations <= MAX_SIMULATIONS else ++decisions <= MAX_FIELD_DECISIONS
        }
    }
}
