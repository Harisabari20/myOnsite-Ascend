package engine

import agents.ComparatorAgent
import agents.ExtractorAgent
import agents.ValidatorAgent
import model.AgentVersionEntry
import model.AuditResponse
import model.DecisionTraceEntry
import model.EvidenceEntry
import model.FinalStateResponse
import model.ReconciledState
import model.StoredEvent

data class ReconciliationResult(
        val finalState: ReconciledState,
        val decisionTrace: List<DecisionTraceEntry>,
        val evidence: List<EvidenceEntry>,
        val versionHistory: Map<String, List<AgentVersionEntry>>
)

object ReconciliationEngine {
    fun reconcile(events: List<StoredEvent>): ReconciliationResult {
        val sortedEvents =
                events.sortedWith(compareBy<StoredEvent> { it.timestamp }.thenBy { it.id })

        var state = ReconciledState(emptyMap())
        val trace = mutableListOf<DecisionTraceEntry>()
        val evidence = mutableListOf<EvidenceEntry>()
        val versionHistory = linkedMapOf<String, MutableList<AgentVersionEntry>>()

        for (event in sortedEvents) {
            val extractorVersion = (versionHistory["Extractor"]?.size ?: 0) + 1
            val extractor = ExtractorAgent.process(event, extractorVersion)
            trace.addAll(extractor.trace)
            evidence.addAll(extractor.evidence)
            versionHistory.getOrPut("Extractor") { mutableListOf() }.add(extractor.version)

            val validatorVersion = (versionHistory["Validator"]?.size ?: 0) + 1
            val validator = ValidatorAgent.process(event, extractor.skills, validatorVersion)
            trace.addAll(validator.trace)
            evidence.addAll(validator.evidence)
            versionHistory.getOrPut("Validator") { mutableListOf() }.add(validator.version)

            val comparatorVersion = (versionHistory["Comparator"]?.size ?: 0) + 1
            val comparator =
                    ComparatorAgent.process(event, validator.skills, state, comparatorVersion)
            state = comparator.state
            trace.addAll(comparator.trace)
            evidence.addAll(comparator.evidence)
            versionHistory.getOrPut("Comparator") { mutableListOf() }.add(comparator.version)
        }

        return ReconciliationResult(
                finalState = state,
                decisionTrace = trace,
                evidence = evidence,
                versionHistory = versionHistory.mapValues { it.value.toList() }
        )
    }

    fun audit(userId: String, events: List<StoredEvent>): AuditResponse {
        val userEvents = events.filter { it.userId == userId }
        val result = reconcile(userEvents)
        return toAuditResponse(userId, result)
    }

    fun replay(eventIds: List<String>, allEvents: List<StoredEvent>): List<AuditResponse> {
        val idSet = eventIds.toSet()
        val selected =
                allEvents
                        .filter { it.id in idSet }
                        .sortedWith(compareBy<StoredEvent> { it.timestamp }.thenBy { it.id })

        val userIds = selected.map { it.userId }.distinct().sorted()
        return userIds.map { userId ->
            val userSelected = selected.filter { it.userId == userId }
            val result = reconcile(userSelected)
            toAuditResponse(userId, result)
        }
    }

    private fun toAuditResponse(userId: String, result: ReconciliationResult): AuditResponse {
        val skills = result.finalState.skills.keys.sorted()
        return AuditResponse(
                user_id = userId,
                final_state = FinalStateResponse(skills = skills),
                decision_trace = result.decisionTrace,
                version_history = result.versionHistory,
                evidence = result.evidence
        )
    }
}
