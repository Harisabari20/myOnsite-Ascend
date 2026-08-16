import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import model.IncomingEvent
import server.module
import store.EventStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MalformedInputTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun emptyUserIdReturns400AndDoesNotStoreEvent() = testApplication {
        val store = EventStore()
        application { module(store) }

        val response = client.post("/events") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":"job_seeker","user_id":"","timestamp":"2026-05-01T10:00:00Z","skills":["Python"],"confidence_score":0.8}""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(0, store.size())
    }

    @Test
    fun outOfRangeConfidenceReturns400() = testApplication {
        val store = EventStore()
        application { module(store) }

        val response = client.post("/events") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":"linkedin","user_id":"user_m","timestamp":"2026-05-02T10:00:00Z","skills":["Java"],"confidence_score":1.5}""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(0, store.size())
    }

    @Test
    fun invalidSourceReturns400() = testApplication {
        val store = EventStore()
        application { module(store) }

        val response = client.post("/events") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":"invalid_source","user_id":"user_m","timestamp":"2026-05-03T10:00:00Z","skills":["Kotlin"],"confidence_score":0.7}""")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("source"))
        assertEquals(0, store.size())
    }

    @Test
    fun validEventAfterMalformedOnesIsStored() = testApplication {
        val store = EventStore()
        application { module(store) }

        client.post("/events") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":"job_seeker","user_id":"","timestamp":"2026-05-01T10:00:00Z","skills":["Python"],"confidence_score":0.8}""")
        }
        client.post("/events") {
            contentType(ContentType.Application.Json)
            setBody("""{"source":"hr_portal","user_id":"user_malformed","timestamp":"2026-05-04T10:00:00Z","skills":["Docker"],"confidence_score":0.85}""")
        }

        assertEquals(1, store.size())
        val audit = client.get("/audit/user_malformed")
        assertEquals(HttpStatusCode.OK, audit.status)
        assertTrue(audit.bodyAsText().contains("Docker"))
    }
}
