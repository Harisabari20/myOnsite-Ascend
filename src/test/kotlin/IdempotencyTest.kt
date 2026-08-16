import engine.ReconciliationEngine
import model.EventSource
import model.IncomingEvent
import model.fromIncoming
import store.EventStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IdempotencyTest {
    @Test
    fun sameEventStoredTwiceProducesIdenticalStateAndTraceLength() {
        val incoming = IncomingEvent(
            source = "linkedin",
            user_id = "user_idem",
            timestamp = "2026-01-01T10:00:00Z",
            skills = listOf("Python", "Java"),
            confidence_score = 0.8
        )
        val store = EventStore()
        val event = fromIncoming(incoming, EventSource.linkedin)

        assertTrue(store.store(event))
        val auditAfterFirst = ReconciliationEngine.audit("user_idem", store.allEvents())

        assertFalse(store.store(event))
        val auditAfterDuplicate = ReconciliationEngine.audit("user_idem", store.allEvents())

        assertEquals(auditAfterFirst.final_state.skills, auditAfterDuplicate.final_state.skills)
        assertEquals(auditAfterFirst.decision_trace.size, auditAfterDuplicate.decision_trace.size)
        assertEquals(1, store.size())
    }

    @Test
    fun duplicateIngestionDoesNotExpandStoredEvents() {
        val incoming = IncomingEvent(
            source = "job_seeker",
            user_id = "user_idem2",
            timestamp = "2026-02-01T08:00:00Z",
            skills = listOf("Kotlin"),
            confidence_score = 0.9
        )
        val store = EventStore()
        val event = fromIncoming(incoming, EventSource.job_seeker)

        repeat(3) { store.store(event) }

        assertEquals(1, store.size())
        val audit = ReconciliationEngine.audit("user_idem2", store.allEvents())
        assertEquals(listOf("Kotlin"), audit.final_state.skills)
    }
}
