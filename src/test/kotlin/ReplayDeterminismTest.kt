import engine.ReconciliationEngine
import model.EventSource
import model.StoredEvent
import store.EventStore
import kotlin.test.Test
import kotlin.test.assertEquals

class ReplayDeterminismTest {
    @Test
    fun replayOutputMatchesAuditForSameEventSet() {
        val store = EventStore()
        val events = listOf(
            StoredEvent("r1", EventSource.job_seeker, "user_replay", "2026-06-01T10:00:00Z", listOf("Python"), 0.7),
            StoredEvent("r2", EventSource.linkedin, "user_replay", "2026-06-02T10:00:00Z", listOf("Java"), 0.8),
            StoredEvent("r3", EventSource.hr_portal, "user_replay", "2026-06-03T10:00:00Z", listOf("Kotlin"), 0.9)
        )
        events.forEach { store.store(it) }

        val allStored = store.allEvents()
        val audit = ReconciliationEngine.audit("user_replay", allStored)
        val replay = ReconciliationEngine.replay(listOf("r1", "r2", "r3"), allStored).single()

        assertEquals(audit.user_id, replay.user_id)
        assertEquals(audit.final_state.skills, replay.final_state.skills)
        assertEquals(audit.decision_trace, replay.decision_trace)
    }
}
