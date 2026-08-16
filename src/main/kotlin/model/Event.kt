package model

import java.security.MessageDigest
import kotlinx.serialization.Serializable

enum class EventSource(val reliability: Int) {
    job_seeker(1),
    linkedin(2),
    hr_portal(3);

    companion object {
        fun fromString(value: String): EventSource? =
                entries.find { it.name.equals(value.trim(), ignoreCase = true) }
    }
}

@Serializable
data class IncomingEvent(
        val source: String,
        val user_id: String,
        val timestamp: String,
        val skills: List<String>,
        val confidence_score: Double
)

data class StoredEvent(
        val id: String,
        val source: EventSource,
        val userId: String,
        val timestamp: String,
        val skills: List<String>,
        val confidenceScore: Double
) : Comparable<StoredEvent> {
    override fun compareTo(other: StoredEvent): Int {
        val timestampCompare = timestamp.compareTo(other.timestamp)
        return if (timestampCompare != 0) timestampCompare else id.compareTo(other.id)
    }
}

data class SkillClaim(
        val skill: String,
        val source: EventSource,
        val timestamp: String,
        val confidenceScore: Double,
        val eventId: String
)

data class ReconciledState(val skills: Map<String, SkillClaim>)

@Serializable
data class DecisionTraceEntry(
        val event: String,
        val agent: String,
        val action: String,
        val reason: String,
        val timestamp: String
)

@Serializable
data class EvidenceEntry(
        val event: String,
        val agent: String,
        val action: String,
        val reason: String,
        val timestamp: String,
        val source: String? = null,
        val confidence_score: Double? = null,
        val original_skills: List<String> = emptyList(),
        val normalized_skills: List<String> = emptyList(),
        val decision: String? = null
)

@Serializable
data class AgentVersionEntry(
        val version: Int,
        val event: String,
        val timestamp: String,
        val skills: List<String> = emptyList(),
        val decision: String? = null,
        val reason: String? = null
)

@Serializable data class FinalStateResponse(val skills: List<String>)

@Serializable
data class AuditResponse(
        val user_id: String,
        val final_state: FinalStateResponse,
        val decision_trace: List<DecisionTraceEntry>,
        val version_history: Map<String, List<AgentVersionEntry>> = emptyMap(),
        val evidence: List<EvidenceEntry> = emptyList()
)

@Serializable
data class EventIngestResponse(val event_id: String, val stored: Boolean, val duplicate: Boolean)

@Serializable data class ReplayRequest(val event_ids: List<String>)

@Serializable data class ReplayResponse(val users: List<AuditResponse>)

@Serializable data class ErrorResponse(val error: String)

@Serializable
data class CsvImportResponse(
        val accepted: Int,
        val stored: Int,
        val duplicates: Int,
        val rejected: Int,
        val event_ids: List<String> = emptyList()
)

object EventIdGenerator {
    fun computeId(
            source: String,
            userId: String,
            timestamp: String,
            skills: List<String>,
            confidenceScore: Double
    ): String {
        val canonical = buildString {
            append(source.trim())
            append('|')
            append(userId.trim())
            append('|')
            append(timestamp.trim())
            append('|')
            append(
                    skills
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .map { it.lowercase() }
                            .distinct()
                            .sorted()
                            .joinToString(",")
            )
            append('|')
            append(String.format("%.6f", confidenceScore))
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(canonical.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }
}

fun fromIncoming(incoming: IncomingEvent, source: EventSource): StoredEvent {
    val id =
            EventIdGenerator.computeId(
                    source.name,
                    incoming.user_id,
                    incoming.timestamp,
                    incoming.skills,
                    incoming.confidence_score
            )
    return StoredEvent(
            id = id,
            source = source,
            userId = incoming.user_id,
            timestamp = incoming.timestamp,
            skills = incoming.skills,
            confidenceScore = incoming.confidence_score
    )
}
