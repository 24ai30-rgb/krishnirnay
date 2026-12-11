package com.krishinirnay.core.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * One typed JSON value on the app's existing DataStore. [update] reads, changes and writes inside a single
 * `DataStore.edit`, so two writers at the same time can never lose each other's change.
 */
class JsonStore<T>(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    name: String,
    private val serializer: KSerializer<T>,
    private val default: T,
) {
    private val key = stringPreferencesKey(name)

    /** [default] until the first read finishes; use [read] when the saved value itself matters. */
    val flow: StateFlow<T> = dataStore.data
        .map { it[key] }
        .distinctUntilChanged() // any other key's write re-emits the whole file; only decode when ours changed
        .map(::decode)
        .stateIn(scope, SharingStarted.Eagerly, default)

    val current: T get() = flow.value

    suspend fun read(): T = decode(dataStore.data.map { it[key] }.first())

    suspend fun update(transform: (T) -> T) {
        dataStore.edit { it[key] = JSON.encodeToString(serializer, transform(decode(it[key]))) }
    }

    private fun decode(raw: String?): T =
        raw?.let { runCatching { JSON.decodeFromString(serializer, it) }.getOrNull() } ?: default

    private companion object {
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }
}
