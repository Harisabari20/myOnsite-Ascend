package agents

import model.AgentVersionEntry
import model.DecisionTraceEntry
import model.EvidenceEntry
import model.ReconciledState
import model.SkillClaim
import model.StoredEvent

data class ComparatorResult(
        val state: ReconciledState,
        val trace: List<DecisionTraceEntry>,
        val evidence: List<EvidenceEntry>,
        val version: AgentVersionEntry
)

object ComparatorAgent {
    fun process(
            event: StoredEvent,
            validatedSkills: List<String>,
            currentState: ReconciledState,
            versionNumber: Int = 1
    ): ComparatorResult {
        val updatedSkills = currentState.skills.toMutableMap()
        val traces = mutableListOf<DecisionTraceEntry>()
        val evidence = mutableListOf<EvidenceEntry>()

        for (skill in validatedSkills.distinct()) {
            val candidate =
                    SkillClaim(
                            skill = skill,
                            source = event.source,
                            timestamp = event.timestamp,
                            confidenceScore = event.confidenceScore,
                            eventId = event.id
                    )

            val existing = updatedSkills[skill]
            if (existing == null) {
                updatedSkills[skill] = candidate
                traces.add(
                        DecisionTraceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "processed",
                                reason = "accepted",
                                timestamp = event.timestamp
                        )
                )
                evidence.add(
                        EvidenceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "processed",
                                reason = "accepted",
                                timestamp = event.timestamp,
                                source = event.source.name,
                                confidence_score = event.confidenceScore,
                                original_skills = event.skills,
                                normalized_skills = listOf(skill),
                                decision = "accepted"
                        )
                )
            } else if (existing == candidate) {
                traces.add(
                        DecisionTraceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "processed",
                                reason = "accepted",
                                timestamp = event.timestamp
                        )
                )
                evidence.add(
                        EvidenceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "processed",
                                reason = "accepted",
                                timestamp = event.timestamp,
                                source = event.source.name,
                                confidence_score = event.confidenceScore,
                                original_skills = event.skills,
                                normalized_skills = listOf(skill),
                                decision = "accepted"
                        )
                )
            } else {
                val winnerAndReason = chooseWinner(existing, candidate)
                val winner = winnerAndReason.first
                val reason = winnerAndReason.second
                updatedSkills[skill] = winner
                traces.add(
                        DecisionTraceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "conflicted",
                                reason = reason,
                                timestamp = event.timestamp
                        )
                )
                evidence.add(
                        EvidenceEntry(
                                event = event.id,
                                agent = "Comparator",
                                action = "conflicted",
                                reason = reason,
                                timestamp = event.timestamp,
                                source = event.source.name,
                                confidence_score = event.confidenceScore,
                                original_skills = event.skills,
                                normalized_skills = listOf(skill),
                                decision = if (winner == candidate) "accepted" else "rejected"
                        )
                )
            }
        }

        val version =
                AgentVersionEntry(
                        version = versionNumber,
                        event = event.id,
                        timestamp = event.timestamp,
                        skills = updatedSkills.keys.sorted(),
                        decision = "reconciled",
                        reason =
                                if (traces.any { it.action == "conflicted" }) "conflict_resolution"
                                else "accepted"
                )

        return ComparatorResult(
                state = ReconciledState(updatedSkills),
                trace =
                        traces.ifEmpty {
                            listOf(
                                    DecisionTraceEntry(
                                            event = event.id,
                                            agent = "Comparator",
                                            action = "processed",
                                            reason = "accepted",
                                            timestamp = event.timestamp
                                    )
                            )
                        },
                evidence = evidence,
                version = version
        )
    }

    private fun chooseWinner(existing: SkillClaim, incoming: SkillClaim): Pair<SkillClaim, String> {
        val confidenceDelta = kotlin.math.abs(incoming.confidenceScore - existing.confidenceScore)
        if (confidenceDelta > 0.2) {
            return if (incoming.confidenceScore > existing.confidenceScore) {
                incoming to "confidence_conflict"
            } else {
                existing to "confidence_conflict"
            }
        }

        if (incoming.timestamp != existing.timestamp) {
            return if (incoming.timestamp > existing.timestamp) {
                incoming to "timestamp_conflict"
            } else {
                existing to "timestamp_conflict"
            }
        }

        if (incoming.source.reliability != existing.source.reliability) {
            return if (incoming.source.reliability > existing.source.reliability) {
                incoming to "source_reliability_conflict"
            } else {
                existing to "source_reliability_conflict"
            }
        }

        return if (incoming.eventId > existing.eventId) {
            incoming to "event_id_tiebreaker"
        } else {
            existing to "event_id_tiebreaker"
        }
    }
}
