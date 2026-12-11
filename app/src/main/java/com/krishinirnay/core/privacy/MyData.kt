package com.krishinirnay.core.privacy

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.google.firebase.auth.FirebaseAuth
import com.krishinirnay.core.data.firebase.FarmerCloudProfileRepository
import com.krishinirnay.core.photo.newSharedFile
import com.krishinirnay.core.photo.uriFor
import com.krishinirnay.core.pump.FirebasePump
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** "Download my data" and "Delete my data": the phone's own store and the farmer's Firestore document. */
@Singleton
class MyData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val cloud: FarmerCloudProfileRepository,
    private val pump: FirebasePump,
    private val auth: FirebaseAuth,
) {
    /** One readable JSON file. `cloud` is null when nobody is logged in and a short note when it could not be read. */
    suspend fun export(): Uri = withContext(Dispatchers.IO) {
        val online = auth.currentUser?.uid?.let { uid ->
            withTimeoutOrNull(CLOUD_WAIT_MS) { cloud.rawDocument(uid).getOrNull()?.let(::cloudJson) } ?: JsonPrimitive("could not be read now")
        }
        val text = JSON.encodeToString(JsonObject.serializer(), exportJson(dataStore.data.first().asMap().mapKeys { it.key.name }, online, Instant.now()))
        newSharedFile(context, "krishinirnay_my_data.json").apply { writeText(text) }.let { uriFor(context, it) }
    }

    /**
     * Online copy and account first, then everything on the phone. False = the online copy could not be deleted, and
     * then the phone is left alone too: the farmer must never believe something is gone while a copy remains.
     * On success Android itself wipes the app's storage and closes the app.
     */
    suspend fun deleteAll(): Boolean {
        val user = auth.currentUser
        if (user != null) {
            val gone = withTimeoutOrNull(CLOUD_WAIT_MS) { cloud.delete(user.uid).isSuccess && pump.deleteAll(user.uid) } == true
            if (!gone) return false
            // Firebase refuses this after a long time without a login; the e-mail then stays, but no farm data does.
            withTimeoutOrNull(CLOUD_WAIT_MS) { runCatching { user.delete().await() } }?.onFailure { Log.w("MyData", "account not deleted: ${it.javaClass.simpleName}") }
        }
        return context.getSystemService(ActivityManager::class.java).clearApplicationUserData()
    }

    private fun cloudJson(document: Map<String, Any?>) = JsonObject(document.mapValues { (_, value) -> jsonOf(value) })

    companion object {
        private const val CLOUD_WAIT_MS = 15_000L
        private val JSON = Json { prettyPrint = true }

        internal fun exportJson(phone: Map<String, Any>, cloud: JsonElement?, now: Instant) = JsonObject(
            mapOf(
                "app" to JsonPrimitive("KrishiNirnay"),
                "exportedAt" to JsonPrimitive(now.toString()),
                "onThisPhone" to JsonObject(phone.toSortedMap().mapValues { (_, value) -> jsonOf(value) }),
                "online" to (cloud ?: JsonNull),
            ),
        )

        /** Most stored values are JSON text themselves: shown as a structure, not as one long quoted line. */
        private fun jsonOf(value: Any?): JsonElement = when (value) {
            null -> JsonNull
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            else -> value.toString().let { text ->
                if (text.startsWith("{") || text.startsWith("[")) runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: JsonPrimitive(text) else JsonPrimitive(text)
            }
        }
    }
}
