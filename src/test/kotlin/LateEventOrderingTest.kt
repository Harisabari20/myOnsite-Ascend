import engine.ReconciliationEngine
import model.EventSource
import model.StoredEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class LateEventOrderingTest {
    @Test
    fun shuffledIngestionOrderProducesSameFinalStateAsChronologicalOrder() {
        val early = StoredEvent(
            id = "a",
            source = EventSource.job_seeker,
            userId = "user_late_test",
            timestamp = "2026-03-05T08:00:00Z",
            skills = listOf("Python 3"),
            confidenceScore = 0.75
        )
        val mid = StoredEvent(
            id = "b",
            source = EventSource.linkedin,
            userId = "user_late_test",
            timestamp = "2026-03-10T10:00:00Z",
            skills = listOf("PostgreSQL"),
            confidenceScore = 0.85
        )
        val late = StoredEvent(
            id = "c",
            source = EventSource.hr_portal,
            userId = "user_late_test",
            timestamp = "2026-03-15T14:00:00Z",
            skills = listOf("AWS"),
            confidenceScore = 0.90
        )

        val chronological = ReconciliationEngine.reconcile(listOf(early, mid, late))
        val shuffled = ReconciliationEngine.reconcile(listOf(late, early, mid))

        assertEquals(
            chronological.finalState.skills.keys.sorted(),
            shuffled.finalState.skills.keys.sorted()
        )
        assertEquals(chronological.decisionTrace.size, shuffled.decisionTrace.size)
    }
}
