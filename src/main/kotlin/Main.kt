import io.ktor.serialization.kotlinx.json.json
import java.io.File
import kotlinx.serialization.json.Json
import model.AuditResponse
import model.IncomingEvent
import server.createServer
import server.getAudit
import server.ingestEvent
import store.EventStore

fun main(args: Array<String>) {
    val eventStore = EventStore()

    // ---------------------------------------------------------
    // JSON FIXTURE SUPPORT
    // Usage:
    // ./gradlew run --args="--fixture fixtures/events.json"
    // ---------------------------------------------------------
    val fixtureIndex = args.indexOf("--fixture")

    if (fixtureIndex >= 0) {
        val fixturePath =
                args.getOrNull(fixtureIndex + 1) ?: error("Usage: --fixture <path-to-fixture.json>")

        loadFixture(fixturePath, eventStore)
        printAuditForAllUsers(eventStore)
        return
    }

    // ---------------------------------------------------------
    // CSV FIXTURE SUPPORT
    // Usage:
    // ./gradlew run --args="--csv fixtures/events.csv"
    // ---------------------------------------------------------
    val csvIndex = args.indexOf("--csv")

    if (csvIndex >= 0) {
        val csvPath = args.getOrNull(csvIndex + 1) ?: error("Usage: --csv <path-to-events.csv>")

        loadCsvFixture(csvPath, eventStore)
        printAuditForAllUsers(eventStore)
        return
    }

    // ---------------------------------------------------------
    // NORMAL SERVER MODE
    // ---------------------------------------------------------
    val port =
            args.firstOrNull { it.startsWith("--port=") }?.substringAfter("--port=")?.toIntOrNull()
                    ?: 8080

    println("Starting Resume Intelligence Engine on http://localhost:$port")

    createServer(eventStore, port)
}

// -------------------------------------------------------------
// JSON CONFIGURATION
// -------------------------------------------------------------

private val json = Json {
    ignoreUnknownKeys = true
    isLenient = false
    prettyPrint = true
}

// -------------------------------------------------------------
// JSON FIXTURE LOADER
// -------------------------------------------------------------

private fun loadFixture(path: String, eventStore: EventStore) {
    val file = File(path)

    require(file.exists()) { "Fixture file not found: $path" }

    val content = file.readText()

    val fixture = json.decodeFromString<FixtureFile>(content)

    println("Loading fixture: ${file.name}")
    println("Description: ${fixture.description}")
    println("-".repeat(60))

    for (event in fixture.events) {

        val result =
                try {
                    ingestEvent(eventStore, event)
                } catch (e: Exception) {

                    println(
                            "REJECTED: ${e.message} " +
                                    "| source=${event.source} " +
                                    "user=${event.user_id}"
                    )

                    continue
                }

        val status =
                if (result.stored) {
                    "STORED"
                } else {
                    "DUPLICATE"
                }

        println("$status " + "event_id=${result.event_id.take(16)}... " + "user=${event.user_id}")
    }

    println("-".repeat(60))
}

// -------------------------------------------------------------
// CSV FIXTURE LOADER
//
// CSV format:
//
// source,user_id,timestamp,skills,confidence_score
//
// Example:
//
// job_seeker,user123,2026-08-16T05:21:44Z,"Java|Kotlin|SQL",0.95
// linkedin,user123,2026-08-16T06:00:00Z,"Java|Python|SQL",0.90
// hr_portal,user123,2026-08-16T07:00:00Z,"Java|Kotlin|SQL|Python",0.98
// -------------------------------------------------------------

private fun loadCsvFixture(path: String, eventStore: EventStore) {
    val file = File(path)

    require(file.exists()) { "CSV fixture file not found: $path" }

    println("Loading CSV fixture: ${file.name}")
    println("-".repeat(60))

    file.bufferedReader().useLines { lines ->
        val iterator = lines.iterator()

        // Skip CSV header
        if (iterator.hasNext()) {
            iterator.next()
        }

        var lineNumber = 1

        while (iterator.hasNext()) {

            lineNumber++

            val line = iterator.next()

            // Ignore empty lines
            if (line.isBlank()) {
                continue
            }

            try {

                val columns = parseCsvLine(line)

                // We expect exactly 5 columns
                if (columns.size != 5) {

                    println(
                            "REJECTED line $lineNumber: " +
                                    "expected 5 columns but found ${columns.size}"
                    )

                    continue
                }

                val source = columns[0].trim()

                val userId = columns[1].trim()

                val timestamp = columns[2].trim()

                val skills = columns[3].split("|").map { it.trim() }.filter { it.isNotBlank() }

                val confidenceScore = columns[4].trim().toDoubleOrNull()

                // Invalid confidence score
                if (confidenceScore == null) {

                    println("REJECTED line $lineNumber: " + "invalid confidence_score")

                    continue
                }

                // Convert CSV row into the same IncomingEvent
                // used by POST /events
                val event =
                        IncomingEvent(
                                source = source,
                                user_id = userId,
                                timestamp = timestamp,
                                skills = skills,
                                confidence_score = confidenceScore
                        )

                // Use the SAME ingestion logic as API requests.
                // This ensures validation and idempotency are shared.
                val result =
                        try {

                            ingestEvent(eventStore, event)
                        } catch (e: Exception) {

                            println("REJECTED line $lineNumber: ${e.message}")

                            continue
                        }

                val status =
                        if (result.stored) {
                            "STORED"
                        } else {
                            "DUPLICATE"
                        }

                println(
                        "$status " +
                                "event_id=${result.event_id.take(16)}... " +
                                "user=$userId " +
                                "source=$source"
                )
            } catch (e: Exception) {

                println("REJECTED line $lineNumber: ${e.message}")
            }
        }
    }

    println("-".repeat(60))
}

// -------------------------------------------------------------
// SIMPLE CSV PARSER
//
// Supports values surrounded by quotes.
//
// Example:
//
// user123,"Java|Kotlin|SQL",0.95
// -------------------------------------------------------------

private fun parseCsvLine(line: String): List<String> {

    val result = mutableListOf<String>()

    val current = StringBuilder()

    var insideQuotes = false

    for (character in line) {

        when {
            character == '"' -> {
                insideQuotes = !insideQuotes
            }
            character == ',' && !insideQuotes -> {

                result.add(current.toString())

                current.clear()
            }
            else -> {
                current.append(character)
            }
        }
    }

    // Add final column
    result.add(current.toString())

    return result
}

// -------------------------------------------------------------
// PRINT AUDIT FOR ALL USERS
// -------------------------------------------------------------

private fun printAuditForAllUsers(eventStore: EventStore) {

    val userIds = eventStore.allEvents().map { it.userId }.distinct().sorted()

    if (userIds.isEmpty()) {

        println("No events stored — nothing to audit.")

        return
    }

    for (userId in userIds) {

        val audit = getAudit(eventStore, userId)

        println()

        println("AUDIT for user: $userId")

        println(json.encodeToString(AuditResponse.serializer(), audit))
    }
}

// -------------------------------------------------------------
// JSON FIXTURE MODEL
// -------------------------------------------------------------

@kotlinx.serialization.Serializable
private data class FixtureFile(val description: String = "", val events: List<IncomingEvent>)
