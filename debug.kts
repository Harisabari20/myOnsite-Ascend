import engine.ReconciliationEngine
import model.EventSource
import model.StoredEvent

val earlier = StoredEvent("t1", EventSource.job_seeker, "user_conflict_test", "2026-04-03T09:00:00Z", listOf("Java"), 0.60)
val later = StoredEvent("t2", EventSource.linkedin, "user_conflict_test", "2026-04-05T12:00:00Z", listOf("Java"), 0.65)
val result = ReconciliationEngine.reconcile(listOf(earlier, later))
println(result.finalState.skills)
println(result.decisionTrace)

val seeker = StoredEvent("s1", EventSource.job_seeker, "user_conflict_test", "2026-04-10T08:00:00Z", listOf("Kotlin"), 0.70)
val linkedin = StoredEvent("s2", EventSource.linkedin, "user_conflict_test", "2026-04-10T08:00:00Z", listOf("Kotlin"), 0.72)
val hr = StoredEvent("s3", EventSource.hr_portal, "user_conflict_test", "2026-04-10T08:00:00Z", listOf("Kotlin"), 0.71)
val result2 = ReconciliationEngine.reconcile(listOf(seeker, linkedin, hr))
println(result2.finalState.skills)
println(result2.decisionTrace)
