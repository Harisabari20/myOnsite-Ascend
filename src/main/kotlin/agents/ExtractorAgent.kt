package agents

import model.AgentVersionEntry
import model.DecisionTraceEntry
import model.EvidenceEntry
import model.StoredEvent
import taxonomy.SkillTaxonomy

data class ExtractorResult(
        val skills: List<String>,
        val trace: List<DecisionTraceEntry>,
        val evidence: List<EvidenceEntry>,
        val version: AgentVersionEntry
)

object ExtractorAgent {
    fun process(event: StoredEvent, versionNumber: Int = 1): ExtractorResult {
        val rawSkills = event.skills.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        val normalizedSkills =
                rawSkills
                        .map { SkillTaxonomy.canonicalize(it) }
                        .filter { it.isNotEmpty() }
                        .distinct()

        val trace =
                listOf(
                        DecisionTraceEntry(
                                event = event.id,
                                agent = "Extractor",
                                action = "processed",
                                reason =
                                        if (normalizedSkills.isNotEmpty()) "skill_normalization"
                                        else "",
                                timestamp = event.timestamp
                        )
                )

        val evidence =
                listOf(
                        EvidenceEntry(
                                event = event.id,
                                agent = "Extractor",
                                action = "processed",
                                reason =
                                        if (rawSkills != normalizedSkills) "skill_normalization"
                                        else "accepted",
                                timestamp = event.timestamp,
                                source = event.source.name,
                                confidence_score = event.confidenceScore,
                                original_skills = rawSkills,
                                normalized_skills = normalizedSkills,
                                decision = "normalized"
                        )
                )

        val version =
                AgentVersionEntry(
                        version = versionNumber,
                        event = event.id,
                        timestamp = event.timestamp,
                        skills = normalizedSkills,
                        decision = "normalized",
                        reason =
                                if (rawSkills != normalizedSkills) "skill_normalization"
                                else "accepted"
                )

        return ExtractorResult(
                skills = normalizedSkills,
                trace = trace,
                evidence = evidence,
                version = version
        )
    }
}
