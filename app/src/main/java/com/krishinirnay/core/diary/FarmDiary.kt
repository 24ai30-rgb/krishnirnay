package com.krishinirnay.core.diary

import android.content.Context
import android.net.Uri
import com.krishinirnay.core.common.ApplicationScope
import com.krishinirnay.core.common.PhoneLocation
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.data.model.AppMode
import com.krishinirnay.core.network.ImageCompressor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The farm diary on this phone: the entries in DataStore, the photos as files beside it. */
@Singleton
class FarmDiary @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val farm: FarmStores,
    private val settings: SettingsRepository,
    private val phone: PhoneLocation,
    private val compressor: ImageCompressor,
) {
    private val folder get() = File(context.filesDir, "diary").apply { mkdirs() }
    private val demo get() = settings.appMode.value == AppMode.MOCK

    /** Newest first, pump runs and waterings included. */
    val timeline: Flow<List<DiaryEntry>> = combine(farm.diary.flow, farm.pumpRuns.flow, farm.waterings.flow, settings.appMode) { entries, runs, waterings, mode ->
        Diary.timeline(entries, runs, waterings, mode == AppMode.MOCK)
    }

    fun photo(name: String) = File(folder, name)

    suspend fun add(new: List<DiaryEntry>) {
        val known = farm.diary.read()
        if (new.all { n -> known.any { it.id == n.id } }) return
        farm.diary.update { Diary.add(it, new) }
        val kept = farm.diary.read().mapNotNullTo(HashSet()) { it.photo }
        known.mapNotNull { it.photo }.filterNot { it in kept }.forEach { photo(it).delete() }
    }

    /** Spray, fertilizer or note typed in by the farmer. */
    suspend fun write(kind: DiaryKind, note: String, atMillis: Long = System.currentTimeMillis()) =
        add(listOf(DiaryEntry("${kind.name}:${System.currentTimeMillis()}", atMillis, kind, note = note.trim(), demo = demo)))

    suspend fun remove(entry: DiaryEntry) {
        if (entry.isOwn) farm.diary.update { list -> list.filterNot { it.id == entry.id } }
    }

    /** [entry] with the photo [jpeg]. The place is filled in a little later: GPS can take some seconds. */
    suspend fun addWithPhoto(entry: DiaryEntry, jpeg: ByteArray) {
        val name = "${entry.kind.name.lowercase()}_${entry.atMillis}.jpg"
        withContext(Dispatchers.IO) { photo(name).writeBytes(jpeg) }
        add(listOf(entry.copy(photo = name, demo = demo)))
        scope.launch {
            val here = phone.now() ?: return@launch
            farm.diary.update { list -> list.map { if (it.id == entry.id) it.copy(latitude = here.latitude, longitude = here.longitude) else it } }
        }
    }

    /** A photo straight from the camera, so its time is the time it was taken. False = not a readable picture. */
    suspend fun addCameraPhoto(uri: Uri, kind: DiaryKind, code: String): Boolean {
        // A dark or blurred photo of a damage is still proof: it is kept as it is.
        val jpeg = withContext(Dispatchers.IO) { runCatching { compressor.compress(uri, checkQuality = false) }.getOrNull() } ?: return false
        val now = System.currentTimeMillis()
        addWithPhoto(DiaryEntry("$kind:$now", now, kind, code = code), jpeg)
        return true
    }
}
