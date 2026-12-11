package com.krishinirnay.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.krishinirnay.core.data.local.FeedbackRepositoryImpl
import com.krishinirnay.core.data.local.FeedbackStore
import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.testutil.InMemoryDataStore
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun entry(action: FeedbackAction, result: FeedbackResult? = null, notes: String? = null) = FeedbackEntry(
    id = "id-1", timestamp = Instant.EPOCH, crop = "Cotton", cropStage = "Flowering",
    recommendation = "IrrigateWaterHigh", actionTaken = action, result = result, notes = notes,
)

/**
 * Real DataStore backed by a temp file — feedback must survive a restart
 * with zero network. Matches [LiveWeatherRepositoryImplTest]'s established
 * pattern: the same [FeedbackStore] instance (a `@Singleton` in production,
 * never recreated mid-process) is reused across two `FeedbackRepositoryImpl`
 * instances to prove a fresh repository correctly reads what an earlier one
 * persisted — constructing a genuinely new on-disk DataStore for the second
 * instance would cross a real (not virtual-time) I/O dispatch that a plain
 * `UnconfinedTestDispatcher` can't deterministically resolve before the test
 * body's very next line runs.
 *
 * The two race tests at the end use [InMemoryDataStore] instead: a hand-written DataStore whose first
 * read can be held back, so the "record() before the load finished" race happens on every run.
 */
class FeedbackRepositoryImplTest {

    private fun newStore(tempDir: File) = FeedbackStore(
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            produceFile = { File(tempDir, "test_feedback.preferences_pb") },
        ),
    )

    private fun createTempDir(): File = File.createTempFile("feedback_test", "").let {
        it.delete()
        it.mkdirs()
        it
    }

    @Test
    fun `starts empty before anything has been recorded`() = runTest(UnconfinedTestDispatcher()) {
        val repo = FeedbackRepositoryImpl(backgroundScope, newStore(createTempDir()))
        assertEquals(emptyList<FeedbackEntry>(), repo.entries.value)
    }

    @Test
    fun `recording YES with a result persists and survives repository recreation`() = runTest(UnconfinedTestDispatcher()) {
        val store = newStore(createTempDir())
        val repo = FeedbackRepositoryImpl(backgroundScope, store)

        repo.record(entry(FeedbackAction.YES, FeedbackResult.CROP_IMPROVED))

        assertEquals(1, repo.entries.value.size)

        val restarted = FeedbackRepositoryImpl(backgroundScope, store)
        assertEquals(listOf(entry(FeedbackAction.YES, FeedbackResult.CROP_IMPROVED)), restarted.entries.value)
    }

    @Test
    fun `recording NO with no result field never invents one`() = runTest(UnconfinedTestDispatcher()) {
        val repo = FeedbackRepositoryImpl(backgroundScope, newStore(createTempDir()))
        repo.record(entry(FeedbackAction.NO))

        assertEquals(FeedbackAction.NO, repo.entries.value.single().actionTaken)
        assertEquals(null, repo.entries.value.single().result)
    }

    @Test
    fun `recording PARTIALLY with optional notes roundtrips the notes`() = runTest(UnconfinedTestDispatcher()) {
        val store = newStore(createTempDir())
        val repo = FeedbackRepositoryImpl(backgroundScope, store)
        repo.record(entry(FeedbackAction.PARTIALLY, FeedbackResult.YIELD_REDUCED, notes = "Rain came late"))

        val restarted = FeedbackRepositoryImpl(backgroundScope, store)
        assertEquals("Rain came late", restarted.entries.value.single().notes)
    }

    @Test
    fun `feedback saved before decision ids existed is still read`() = runTest(UnconfinedTestDispatcher()) {
        val dataStore = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(UnconfinedTestDispatcher()),
            produceFile = { File(createTempDir(), "old.preferences_pb") },
        )
        dataStore.edit {
            it[stringPreferencesKey("feedback_entries")] = """[{"id":"1","timestampMillis":0,"crop":"Wheat","cropStage":null,""" +
                """"recommendation":"IrrigateWaterHigh","actionTaken":"YES","result":"CROP_IMPROVED","notes":null}]"""
        }
        val old = FeedbackRepositoryImpl(backgroundScope, FeedbackStore(dataStore)).load().single()
        assertEquals(FeedbackResult.CROP_IMPROVED, old.result)
        assertEquals(null, old.decisionId)
        assertEquals(false, old.demo)
    }

    @Test
    fun `multiple recordings accumulate rather than overwrite`() = runTest(UnconfinedTestDispatcher()) {
        val repo = FeedbackRepositoryImpl(backgroundScope, newStore(createTempDir()))
        repo.record(entry(FeedbackAction.YES).copy(id = "id-1"))
        repo.record(entry(FeedbackAction.NO).copy(id = "id-2"))

        assertEquals(2, repo.entries.value.size)
        assertTrue(repo.entries.value.map { it.id }.containsAll(listOf("id-1", "id-2")))
    }

    @Test
    fun `a record made before the first load finished is kept, and so is the older history`() = runTest {
        val firstRead = CompletableDeferred<Unit>()
        val dataStore = InMemoryDataStore(firstRead)
        // An older entry is already on disk.
        FeedbackStore(dataStore).save(listOf(entry(FeedbackAction.NO).copy(id = "old")))

        val repo = FeedbackRepositoryImpl(backgroundScope, FeedbackStore(dataStore))
        val recording = launch { repo.record(entry(FeedbackAction.YES).copy(id = "new")) }
        runCurrent()
        assertEquals("nothing may be written before the old history is known", emptyList<FeedbackEntry>(), repo.entries.value)

        firstRead.complete(Unit)
        recording.join()

        assertEquals(listOf("old", "new"), repo.entries.value.map { it.id })
        assertEquals(listOf("old", "new"), FeedbackStore(dataStore).load().map { it.id })
    }

    @Test
    fun `records from many threads at once are all kept`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val store = FeedbackStore(InMemoryDataStore())
        val repo = FeedbackRepositoryImpl(scope, store)

        (1..200).map { n -> scope.launch { repo.record(entry(FeedbackAction.YES).copy(id = "id-$n")) } }.joinAll()

        assertEquals(200, repo.entries.value.size)
        assertEquals(200, store.load().size)
        scope.cancel()
    }
}
