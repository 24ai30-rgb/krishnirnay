package com.krishinirnay.core.audit

import com.krishinirnay.core.data.model.FeedbackEntry
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * User-initiated JSON export of audit records. Contains only what [AuditEvent] holds (no profile name/phone,
 * credentials or tokens). Simulations keep `eventType = SIMULATION`, and farmer feedback keeps its provenance.
 */
object AuditExporter {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun toJson(events: List<AuditEvent>, feedback: List<FeedbackEntry>, exportedAt: Instant): String {
        val eventIds = events.mapTo(HashSet()) { it.eventId }
        val outcomes = feedback.filter { it.auditEventId in eventIds }
        val root: JsonObject = buildJsonObject {
            put("exportedAtMillis", exportedAt.toEpochMilli())
            put("schemaVersion", AuditEvent.SCHEMA_VERSION)
            put("events", JsonArray(events.map { json.encodeToJsonElement(AuditEvent.serializer(), it) }))
            put(
                "farmerReportedOutcomes",
                JsonArray(
                    outcomes.map {
                        buildJsonObject {
                            put("eventId", it.auditEventId)
                            put("recordedAtMillis", it.timestamp.toEpochMilli())
                            put("actionTaken", it.actionTaken.name)
                            put("result", it.result?.name)
                            put("note", it.notes)
                            put("provenance", "FARMER_REPORTED_UNVERIFIED")
                        }
                    },
                ),
            )
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }
}
