package com.krishinirnay.core.pump

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.krishinirnay.BuildConfig
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.data.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** The real pump over `pumps/{uid}` in the Firebase Realtime Database. Contract: docs/firebase-schema.md. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class FirebasePump @Inject constructor(
    @ApplicationScope scope: CoroutineScope,
    settings: SettingsRepository,
    private val auth: FirebaseAuth,
) : PumpDevice {
    private val database: FirebaseDatabase? by lazy {
        BuildConfig.RTDB_URL.ifBlank { null }?.let { url ->
            runCatching { FirebaseDatabase.getInstance(url) }.onFailure { Log.w(TAG, "RTDB address not usable: ${it.javaClass.simpleName}") }.getOrNull()
        }
    }

    private val uid: Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override val link: StateFlow<PumpLink> = combine(settings.appMode, uid) { mode, uid -> uid?.takeIf { mode == AppMode.LIVE } }
        .flatMapLatest { uid ->
            val db = database
            if (db == null || uid == null) return@flatMapLatest flowOf(NOT_SET_UP)
            combine(
                db.getReference("pumps/$uid").values(),
                db.getReference(".info/connected").values(),
                db.getReference(".info/serverTimeOffset").values(),
            ) { pump, connected, offset ->
                val state = if (connected?.getValue(Boolean::class.java) == true) PumpLinkState.READY else PumpLinkState.NO_INTERNET
                PumpLink(state, statusOf(pump?.value as? Map<*, *>, offset?.getValue(Double::class.java)?.toLong() ?: 0))
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, if (BuildConfig.RTDB_URL.isBlank()) NOT_SET_UP else PumpLink(PumpLinkState.CONNECTING))

    override suspend fun send(command: PumpCommand): Boolean {
        val db = database ?: return false
        val uid = auth.currentUser?.uid ?: return false
        if (link.value.state != PumpLinkState.READY) return false
        val arrived = withTimeoutOrNull(SEND_WAIT_MS) {
            runCatching { db.getReference("pumps/$uid").updateChildren(command.toFields()).await() }
                .onFailure { Log.w(TAG, "pump command refused: ${it.javaClass.simpleName}") }.isSuccess
        }
        // Without this the SDK would deliver an "ON" whenever the internet comes back.
        if (arrived == null) db.purgeOutstandingWrites()
        return arrived == true
    }

    /** "Delete my data". True when there is nothing online. */
    suspend fun deleteAll(uid: String): Boolean {
        val db = database ?: return true
        return runCatching { db.getReference("pumps/$uid").removeValue().await() }.isSuccess
    }

    private fun DatabaseReference.values(): Flow<DataSnapshot?> = callbackFlow {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) { trySend(snapshot) }
            override fun onCancelled(error: DatabaseError) {
                Log.w(TAG, "pump data not readable: ${error.code}")
                trySend(null)
            }
        }
        addValueEventListener(listener)
        awaitClose { removeEventListener(listener) }
    }

    companion object {
        private const val TAG = "PUMP"
        private const val SEND_WAIT_MS = 10_000L
        private val NOT_SET_UP = PumpLink(PumpLinkState.NOT_SET_UP)

        internal fun PumpCommand.toFields(): Map<String, Any> = buildMap {
            on?.let {
                put("command", if (it) "ON" else "OFF")
                put("commandAt", ServerValue.TIMESTAMP)
            }
            mode?.let { put("mode", it.name) }
            maxRunMinutes?.let { put("maxRunMinutes", it) }
            waitForPower?.let { put("waitForPower", it) }
        }

        /** [offset] = server clock minus phone clock. Anything missing or odd falls to the safe side: OFF, MANUAL, never seen. */
        internal fun statusOf(node: Map<*, *>?, offset: Long): PumpStatus {
            fun time(key: String) = (node?.get(key) as? Number)?.toLong()?.minus(offset)
            return PumpStatus(
                commandOn = node?.get("command") == "ON",
                commandAt = time("commandAt"),
                mode = if (node?.get("mode") == PumpMode.AUTO.name) PumpMode.AUTO else PumpMode.MANUAL,
                maxRunMinutes = ((node?.get("maxRunMinutes") as? Number)?.toInt() ?: PumpRules.DEFAULT_MAX_RUN_MINUTES)
                    .coerceIn(1, PumpRules.MAX_RUN_CHOICES.max()),
                waitForPower = node?.get("waitForPower") == true,
                running = node?.get("state") == "ON",
                startedAt = time("startedAt"),
                lastSeen = time("lastSeen"),
                hasPower = node?.get("power") as? Boolean,
                deviceStopReason = StopReason.entries.firstOrNull { it.name == node?.get("stopReason") },
            )
        }
    }
}
