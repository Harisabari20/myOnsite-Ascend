import engine.ReconciliationEngine
import model.EventSource
import model.StoredEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConflictResolutionTest {
    @Test
    fun confidenceConflictHigherScoreWins() {
        val low = skillEvent("c1", EventSource.job_seeker, "2026-04-01T10:00:00Z", "Python", 0.40)
        val high = skillEvent("c2", EventSource.linkedin, "2026-04-02T11:00:00Z", "Python", 0.90)

        val result = ReconciliationEngine.reconcile(listOf(low, high))
        val conflict = result.decisionTrace.filter {
            it.agent == "Comparator" && it.action == "conflicted" && it.reason == "confidence_conflict"
        }

        assertTrue(conflict.isNotEmpty())
        assertEquals(listOf("Python"), result.finalState.skills.keys.sorted())
        assertEquals(0.90, result.finalState.skills["Python"]!!.confidenceScore, 0.001)
    }

    @Test
    fun timestampConflictLaterTimestampWinsWhenConfidenceWithinThreshold() {
        val earlier = skillEvent("t1", EventSource.job_seeker, "2026-04-03T09:00:00Z", "Java", 0.60)
        val later = skillEvent("t2", EventSource.linkedin, "2026-04-05T12:00:00Z", "Java", 0.65)

        val result = ReconciliationEngine.reconcile(listOf(earlier, later))
        val conflict = result.decisionTrace.filter {
            it.agent == "Comparator" && it.reason == "timestamp_conflict"
        }

        assertTrue(conflict.isNotEmpty())
        assertEquals("2026-04-05T12:00:00Z", result.finalState.skills["Java"]!!.timestamp)
    }

    @Test
    fun sourceReliabilityConflictHrPortalWins() {
        val seeker = skillEvent("s1", EventSource.job_seeker, "2026-04-10T08:00:00Z", "Kotlin", 0.70)
        val linkedin = skillEvent("s2", EventSource.linkedin, "2026-04-10T08:00:00Z", "Kotlin", 0.72)
        val hr = skillEvent("s3", EventSource.hr_portal, "2026-04-10T08:00:00Z", "Kotlin", 0.71)

        val result = ReconciliationEngine.reconcile(listOf(seeker, linkedin, hr))
        val conflicts = result.decisionTrace.filter {
            it.agent == "Comparator" && it.reason == "source_reliability_conflict"
        }

        assertTrue(conflicts.isNotEmpty())
        assertEquals(EventSource.hr_portal, result.finalState.skills["Kotlin"]!!.source)
    }

    private fun skillEvent(
        id: String,
        source: EventSource,
        timestamp: String,
        skill: String,
        confidence: Double
    ) = StoredEvent(id, source, "user_conflict_test", timestamp, listOf(skill), confidence)
}
