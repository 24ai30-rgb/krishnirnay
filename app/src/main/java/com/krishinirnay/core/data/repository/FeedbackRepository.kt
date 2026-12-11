package com.krishinirnay.core.data.repository

import com.krishinirnay.core.data.model.FeedbackEntry
import kotlinx.coroutines.flow.StateFlow

interface FeedbackRepository {
    val entries: StateFlow<List<FeedbackEntry>>

    /** The saved entries, waiting for the first read from disk: for work that runs before any screen is open. */
    suspend fun load(): List<FeedbackEntry>

    suspend fun record(entry: FeedbackEntry)
}
