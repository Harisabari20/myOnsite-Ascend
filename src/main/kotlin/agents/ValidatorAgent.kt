package agents

import model.AgentVersionEntry
import model.DecisionTraceEntry
import model.EvidenceEntry
import model.StoredEvent
import taxonomy.SkillTaxonomy

data class ValidatorResult(
        val skills: List<String>,
        val trace: List<DecisionTraceEntry>,
        val evidence: List<EvidenceEntry>,
        val version: AgentVersionEntry
)

object ValidatorAgent {
    fun process(
            event: StoredEvent,
            extractedSkills: List<String>,
            versionNumber: Int = 1
    ): ValidatorResult {
        val validated = mutableListOf<String>()
        val traces = mutableListOf<DecisionTraceEntry>()
        val evidence = mutableListOf<EvidenceEntry>()

        for (skill in extractedSkills) {
            val normalized = SkillTaxonomy.canonicalize(skill)
            if (normalized.isBlank()) {
                continue
            }

            val known = SkillTaxonomy.isKnown(normalized)
            if (!known) {
                traces.add(
                        DecisionTraceEntry(
                                event = event.id,
                                agent = "Validator",
                                action = "processed",
                                reason = "invalid_skill",
                                timestamp = event.timestamp
                        )
                )
                evidence.add(
                        EvidenceEntry(
                                event = event.id,
                                agent = "Validator",
                                action = "processed",
                                reason = "invalid_skill",
                                timestamp = event.timestamp,
                                source = event.source.name,
                                confidence_score = event.confidenceScore,
                                original_skills = listOf(skill),
                                normalized_skills = emptyList(),
                                decision = "rejected"
                        )
                )
                continue
            }

            validated.add(normalized)
            traces.add(
                    DecisionTraceEntry(
                            event = event.id,
                            agent = "Validator",
                            action = "processed",
                            reason = if (normalized != skill) "skill_normalization" else "accepted",
                            timestamp = event.timestamp
                    )
            )
            evidence.add(
                    EvidenceEntry(
                            event = event.id,
                            agent = "Validator",
                            action = "processed",
                            reason = if (normalized != skill) "skill_normalization" else "accepted",
                            timestamp = event.timestamp,
                            source = event.source.name,
                            confidence_score = event.confidenceScore,
                            original_skills = listOf(skill),
                            normalized_skills = listOf(normalized),
                            decision = "accepted"
                    )
            )
        }

        val version =
                AgentVersionEntry(
                        version = versionNumber,
                        event = event.id,
                        timestamp = event.timestamp,
                        skills = validated.distinct(),
                        decision = "validated",
                        reason =
                                if (traces.any { it.reason == "invalid_skill" }) "invalid_skill"
                                else "accepted"
                )

        return ValidatorResult(
                skills = validated.distinct(),
                trace =
                        traces.ifEmpty {
                            listOf(
                                    DecisionTraceEntry(
                                            event = event.id,
                                            agent = "Validator",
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
}
