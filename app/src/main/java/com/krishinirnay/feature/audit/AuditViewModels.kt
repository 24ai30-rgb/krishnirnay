package com.krishinirnay.feature.audit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.audit.AuditEvent
import com.krishinirnay.core.audit.AuditExporter
import com.krishinirnay.core.audit.AuditRepository
import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackEntry
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.data.repository.FeedbackRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuditTypeFilter { ALL, ACTUAL, SIMULATED }

enum class AuditDateFilter(val days: Long?) { ANY(null), LAST_DAY(1), LAST_WEEK(7), LAST_MONTH(30) }

data class AuditHistoryUiState(
    val isLoaded: Boolean = false,
    val events: List<AuditEvent> = emptyList(),
    val totalCount: Int = 0,
    val type: AuditTypeFilter = AuditTypeFilter.ALL,
    val date: AuditDateFilter = AuditDateFilter.ANY,
    /** Event ids that have at least one farmer-reported outcome. */
    val withOutcome: Set<String> = emptySet(),
)

/** Pure so it can be unit-tested; [events] newest first. */
internal fun filterAuditEvents(events: List<AuditEvent>, type: AuditTypeFilter, date: AuditDateFilter, now: Instant): List<AuditEvent> {
    val cutoff = date.days?.let { now.minus(Duration.ofDays(it)).toEpochMilli() }
    return events.filter {
        val typeOk = when (type) {
            AuditTypeFilter.ALL -> true
            AuditTypeFilter.ACTUAL -> !it.isSimulation
            AuditTypeFilter.SIMULATED -> it.isSimulation
        }
        typeOk && (cutoff == null || it.createdAtMillis >= cutoff)
    }
}

@HiltViewModel
class AuditHistoryViewModel @Inject constructor(
    private val auditRepository: AuditRepository,
    private val feedbackRepository: FeedbackRepository,
) : ViewModel() {

    private val type = MutableStateFlow(AuditTypeFilter.ALL)
    private val date = MutableStateFlow(AuditDateFilter.ANY)

    val uiState: StateFlow<AuditHistoryUiState> = combine(
        auditRepository.isLoaded,
        auditRepository.events,
        feedbackRepository.entries,
        type,
        date,
    ) { loaded, events, feedback, typeFilter, dateFilter ->
        AuditHistoryUiState(
            isLoaded = loaded,
            events = filterAuditEvents(events, typeFilter, dateFilter, Instant.now()),
            totalCount = events.size,
            type = typeFilter,
            date = dateFilter,
            withOutcome = feedback.mapNotNullTo(HashSet()) { it.auditEventId },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuditHistoryUiState())

    fun setType(value: AuditTypeFilter) { type.value = value }

    fun setDate(value: AuditDateFilter) { date.value = value }

    /** JSON for the records currently shown (at most [EXPORT_LIMIT] newest, to stay within what a share intent can carry). */
    fun exportShown(): String {
        val shown = uiState.value.events.take(EXPORT_LIMIT)
        return AuditExporter.toJson(shown, feedbackRepository.entries.value, Instant.now())
    }

    companion object {
        const val EXPORT_LIMIT = 50
    }
}

data class AuditDetailUiState(
    val isLoaded: Boolean = false,
    val event: AuditEvent? = null,
    val baselineEvent: AuditEvent? = null,
    val relatedSimulations: List<AuditEvent> = emptyList(),
    val outcomes: List<FeedbackEntry> = emptyList(),
    val outcomeSaved: Boolean = false,
)

@HiltViewModel
class AuditDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val auditRepository: AuditRepository,
    private val feedbackRepository: FeedbackRepository,
) : ViewModel() {

    private val eventId: String = checkNotNull(savedStateHandle["eventId"])
    private val outcomeSaved = MutableStateFlow(false)

    val uiState: StateFlow<AuditDetailUiState> = combine(
        auditRepository.isLoaded,
        auditRepository.events,
        feedbackRepository.entries,
        outcomeSaved,
    ) { loaded, events, feedback, saved ->
        val event = events.firstOrNull { it.eventId == eventId }
        AuditDetailUiState(
            isLoaded = loaded,
            event = event,
            baselineEvent = event?.simulation?.baselineEventId?.let { id -> events.firstOrNull { it.eventId == id } },
            relatedSimulations = events.filter { it.simulation?.baselineEventId == eventId },
            outcomes = feedback.filter { it.auditEventId == eventId }.sortedByDescending { it.timestamp },
            outcomeSaved = saved,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuditDetailUiState())

    /**
     * Records the farmer's follow-up as a separate [FeedbackEntry] linked by id — the original audit snapshot is
     * never rewritten. Only real field decisions can receive an outcome; a simulation never happened in the field.
     */
    fun submitOutcome(action: FeedbackAction, result: FeedbackResult?, note: String?) {
        val event = uiState.value.event?.takeIf { !it.isSimulation } ?: return
        val entry = FeedbackEntry(
            id = UUID.randomUUID().toString(),
            timestamp = Instant.now(),
            crop = event.crop,
            cropStage = event.cropStage,
            recommendation = event.decision.recommendation,
            actionTaken = action,
            result = result,
            notes = note?.trim()?.ifBlank { null },
            auditEventId = event.eventId,
        )
        viewModelScope.launch {
            feedbackRepository.record(entry)
            outcomeSaved.update { true }
        }
    }

    fun exportJson(): String? {
        val event = uiState.value.event ?: return null
        val events = listOfNotNull(event, uiState.value.baselineEvent)
        return AuditExporter.toJson(events, feedbackRepository.entries.value, Instant.now())
    }
}
