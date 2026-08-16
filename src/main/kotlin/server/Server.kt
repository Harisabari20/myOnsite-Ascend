package server

import engine.ReconciliationEngine
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.time.Instant
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json
import model.AuditResponse
import model.ErrorResponse
import model.EventIngestResponse
import model.EventSource
import model.IncomingEvent
import model.ReplayRequest
import model.ReplayResponse
import model.fromIncoming
import store.EventStore

class ValidationException(message: String) : Exception(message)

fun createServer(eventStore: EventStore, port: Int = 8080) {
    embeddedServer(Netty, port = port, module = { module(eventStore) }).start(wait = true)
}

fun Application.module(eventStore: EventStore) {

    install(ContentNegotiation) {
        json(
                Json {
                    prettyPrint = true
                    isLenient = false
                    ignoreUnknownKeys = false
                }
        )
    }

    install(StatusPages) {
        exception<ValidationException> { call, cause ->
            call.respond(
                    HttpStatusCode.BadRequest,
                    ErrorResponse(error = cause.message ?: "Invalid request")
            )
        }
    }

    routing {

        // ============================================================
        // FRONTEND
        // ============================================================

        get("/") { call.respondText(UI_HTML, contentType = ContentType.Text.Html) }

        // ============================================================
        // INGEST EVENT
        // ============================================================

        post("/events") {
            val incoming =
                    try {
                        call.receive<IncomingEvent>()
                    } catch (e: Exception) {

                        call.respond(
                                HttpStatusCode.BadRequest,
                                ErrorResponse(error = "Malformed JSON: ${e.message}")
                        )

                        return@post
                    }

            try {
                validateIncomingEvent(incoming)
            } catch (e: ValidationException) {

                call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(error = e.message ?: "Invalid request")
                )

                return@post
            }

            val source = EventSource.fromString(incoming.source)!!

            val storedEvent = fromIncoming(incoming, source)

            val stored = eventStore.store(storedEvent)

            call.respond(
                    EventIngestResponse(
                            event_id = storedEvent.id,
                            stored = stored,
                            duplicate = !stored
                    )
            )
        }

        post("/events/csv") {
            val payload =
                    try {
                        call.receiveText()
                    } catch (e: Exception) {
                        call.respond(
                                HttpStatusCode.BadRequest,
                                ErrorResponse(error = "Malformed CSV payload: ${e.message}")
                        )
                        return@post
                    }

            val rows = payload.split(Regex("\\r?\\n")).filter { it.trim().isNotEmpty() }
            if (rows.size < 2) {
                call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(error = "CSV requires a header row and at least one data row")
                )
                return@post
            }

            val header = rows.first().split(',').map { it.trim() }
            val accepted = mutableListOf<EventIngestResponse>()
            var errors = 0

            for (rowIndex in 1 until rows.size) {
                val raw = rows[rowIndex].trim()
                if (raw.isEmpty()) continue

                val cells = parseCsvRow(raw)
                if (cells.size != 5) {
                    errors += 1
                    continue
                }

                val map = header.zip(cells).toMap()
                val incoming =
                        IncomingEvent(
                                source = map["source"]?.trim().orEmpty(),
                                user_id = map["user_id"]?.trim().orEmpty(),
                                timestamp = map["timestamp"]?.trim().orEmpty(),
                                skills = parseSkillCsvValue(map["skills"] ?: ""),
                                confidence_score = map["confidence_score"]?.trim()?.toDoubleOrNull()
                                                ?: Double.NaN
                        )

                try {
                    validateIncomingEvent(incoming)
                    val storedEvent =
                            fromIncoming(incoming, EventSource.fromString(incoming.source)!!)
                    val stored = eventStore.store(storedEvent)
                    accepted.add(
                            EventIngestResponse(
                                    event_id = storedEvent.id,
                                    stored = stored,
                                    duplicate = !stored
                            )
                    )
                } catch (_: Exception) {
                    errors += 1
                }
            }

            call.respond(
                    mapOf(
                            "accepted" to accepted.size,
                            "stored" to accepted.count { it.stored },
                            "duplicates" to accepted.count { it.duplicate },
                            "rejected" to errors,
                            "event_ids" to accepted.map { it.event_id }
                    )
            )
        }

        // ============================================================
        // REPLAY
        // ============================================================

        post("/events/replay") {
            val request =
                    try {
                        call.receive<ReplayRequest>()
                    } catch (e: Exception) {

                        call.respond(
                                HttpStatusCode.BadRequest,
                                ErrorResponse(error = "Malformed JSON: ${e.message}")
                        )

                        return@post
                    }

            if (request.event_ids.isEmpty()) {

                call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(error = "event_ids must not be empty")
                )

                return@post
            }

            val allEvents = eventStore.allEvents()

            val audits = ReconciliationEngine.replay(request.event_ids, allEvents)

            call.respond(ReplayResponse(users = audits))
        }

        // ============================================================
        // AUDIT
        // ============================================================

        get("/audit/{user_id}") {
            val userId = call.parameters["user_id"]

            if (userId.isNullOrBlank()) {

                call.respond(
                        HttpStatusCode.BadRequest,
                        ErrorResponse(error = "user_id is required")
                )

                return@get
            }

            val events = eventStore.getAllForUser(userId)

            val audit = ReconciliationEngine.audit(userId, events)

            call.respond(audit)
        }
    }
}

// ================================================================
// VALIDATION
// ================================================================

fun parseCsvRow(raw: String): List<String> {
    val result = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        when {
            ch == '"' -> {
                if (inQuotes && i + 1 < raw.length && raw[i + 1] == '"') {
                    current.append('"')
                    i += 2
                    continue
                }
                inQuotes = !inQuotes
                i += 1
                continue
            }
            ch == ',' && !inQuotes -> {
                result.add(current.toString())
                current.clear()
            }
            else -> current.append(ch)
        }
        i += 1
    }
    result.add(current.toString())
    return result.map { it.trim() }
}

fun parseSkillCsvValue(value: String): List<String> =
        value.split('|').map { it.trim() }.filter { it.isNotEmpty() }

fun validateIncomingEvent(event: IncomingEvent) {

    val source =
            EventSource.fromString(event.source)
                    ?: throw ValidationException(
                            "source must be one of: job_seeker, linkedin, hr_portal"
                    )

    if (event.user_id.isBlank()) {
        throw ValidationException("user_id must not be empty")
    }

    if (event.timestamp.isBlank()) {
        throw ValidationException("timestamp must not be empty")
    }

    try {
        Instant.parse(event.timestamp)
    } catch (_: DateTimeParseException) {

        throw ValidationException("timestamp must be a valid ISO 8601 timestamp")
    }

    if (event.skills.isEmpty()) {
        throw ValidationException("skills must not be empty")
    }

    if (event.confidence_score < 0.0 || event.confidence_score > 1.0) {
        throw ValidationException("confidence_score must be between 0.0 and 1.0")
    }

    if (event.skills.any { it.isBlank() }) {
        throw ValidationException("skills must not contain empty strings")
    }
}

// ================================================================
// INGEST HELPER
// ================================================================

fun ingestEvent(eventStore: EventStore, incoming: IncomingEvent): EventIngestResponse {

    validateIncomingEvent(incoming)

    val source = EventSource.fromString(incoming.source)!!

    val storedEvent = fromIncoming(incoming, source)

    val stored = eventStore.store(storedEvent)

    return EventIngestResponse(event_id = storedEvent.id, stored = stored, duplicate = !stored)
}

// ================================================================
// AUDIT HELPER
// ================================================================

fun getAudit(eventStore: EventStore, userId: String): AuditResponse {

    val events = eventStore.getAllForUser(userId)

    return ReconciliationEngine.audit(userId, events)
}

// ================================================================
// FRONTEND
// ================================================================

private val UI_HTML =
        """
<!DOCTYPE html>

<html lang="en">

<head>

    <meta charset="UTF-8">

    <meta
        name="viewport"
        content="width=device-width, initial-scale=1.0"
    >

    <title>
        Resume Intelligence Engine
    </title>


    <style>

        * {
            box-sizing: border-box;
        }


        body {

            margin: 0;

            font-family:
                Arial,
                Helvetica,
                sans-serif;

            background: #f4f6f8;

            color: #1f2937;
        }


        /* HEADER */

        .header {

            background: #111827;

            color: white;

            padding: 28px 40px;

        }


        .header h1 {

            margin: 0;

            font-size: 30px;

        }


        .header p {

            margin: 8px 0 0;

            color: #cbd5e1;

            font-size: 15px;

        }


        /* CONTAINER */

        .container {

            max-width: 1150px;

            margin: 30px auto;

            padding: 0 20px;

        }


        /* GRID */

        .grid {

            display: grid;

            grid-template-columns:
                1fr 1fr;

            gap: 20px;

        }


        /* CARD */

        .card {

            background: white;

            border-radius: 12px;

            padding: 24px;

            margin-bottom: 20px;

            box-shadow:
                0 4px 15px
                rgba(0, 0, 0, 0.08);

        }


        .card h2 {

            margin-top: 0;

            margin-bottom: 20px;

            font-size: 20px;

        }


        /* FORM */

        label {

            display: block;

            margin-top: 14px;

            margin-bottom: 6px;

            font-weight: bold;

            font-size: 14px;

        }


        input {

            width: 100%;

            padding: 11px;

            border:
                1px solid #d1d5db;

            border-radius: 7px;

            font-size: 14px;

        }


        input:focus {

            outline: none;

            border-color: #2563eb;

        }


        /* BUTTON */

        button {

            margin-top: 18px;

            padding: 11px 20px;

            border: none;

            border-radius: 7px;

            cursor: pointer;

            background: #2563eb;

            color: white;

            font-size: 14px;

            font-weight: bold;

        }


        button:hover {

            background: #1d4ed8;

        }


        /* RESULT */

        .status {

            margin-top: 15px;

            padding: 12px;

            background: #f3f4f6;

            border-radius: 7px;

            white-space: pre-wrap;

            overflow-x: auto;

            font-family:
                Consolas,
                monospace;

            font-size: 13px;

        }


        /* SKILLS */

        .skills {

            display: flex;

            flex-wrap: wrap;

            gap: 8px;

        }


        .skill {

            background: #e0e7ff;

            color: #3730a3;

            padding: 7px 12px;

            border-radius: 20px;

            font-size: 14px;

            font-weight: bold;

        }


        /* TRACE */

        .trace {

            margin-top: 10px;

            padding: 14px;

            border-left:
                4px solid #2563eb;

            background: #f8fafc;

            border-radius: 5px;

        }


        .trace.conflict {

            border-left-color:
                #dc2626;

            background: #fef2f2;

        }


        .trace .agent {

            font-weight: bold;

        }


        .trace small {

            color: #6b7280;

        }


        /* BADGE */

        .badge {

            display: inline-block;

            padding: 5px 10px;

            border-radius: 15px;

            font-size: 12px;

            font-weight: bold;

        }


        .success {

            background: #dcfce7;

            color: #166534;

        }


        .duplicate {

            background: #fef3c7;

            color: #92400e;

        }


        /* FOOTER */

        .footer {

            text-align: center;

            color: #6b7280;

            padding: 20px;

            font-size: 13px;

        }


        /* MOBILE */

        @media (max-width: 800px) {

            .grid {

                grid-template-columns: 1fr;

            }


            .header {

                padding: 22px;

            }


            .header h1 {

                font-size: 24px;

            }

        }

    </style>

</head>


<body>


<!-- =========================================================
     HEADER
     ========================================================= -->

<div class="header">

    <h1>
        Resume Intelligence Engine
    </h1>

    <p>
        Temporal Reconciliation &amp;
        Idempotent Audit Replay
    </p>

</div>


<div class="container">


    <!-- =====================================================
         INPUT + AUDIT
         ===================================================== -->

    <div class="grid">


        <!-- EVENT -->

        <div class="card">

            <h2>
                Ingest Resume Event
            </h2>


            <label>
                User ID
            </label>

            <input
                id="userId"
                value="user123"
            >


            <label>
                Source
            </label>

            <input
                id="source"
                value="job_seeker"
            >


            <label>
                Skills
            </label>

            <input
                id="skills"
                value="Java,Kotlin,SQL"
            >


            <label>
                Confidence Score
            </label>

            <input
                id="confidence"
                type="number"
                min="0"
                max="1"
                step="0.01"
                value="0.95"
            >


            <button
                onclick="ingestEvent()"
            >
                Store Event
            </button>


            <div
                id="eventResult"
                class="status"
            >
                Waiting for event...
            </div>

        </div>


        <!-- AUDIT -->

        <div class="card">

            <h2>
                User Audit
            </h2>


            <label>
                User ID
            </label>

            <input
                id="auditUser"
                value="user123"
            >


            <button
                onclick="loadAudit()"
            >
                Load Audit
            </button>


            <div
                id="auditResult"
                class="status"
            >
                No audit loaded.
            </div>

        </div>

    </div>


    <!-- =====================================================
         CURRENT SKILLS
         ===================================================== -->

    <div class="card">

        <h2>
            Current Skills
        </h2>

        <div
            id="skillsResult"
            class="skills"
        >
            No skills loaded.
        </div>

    </div>


    <!-- =====================================================
         DECISION TRACE
         ===================================================== -->

    <div class="card">

        <h2>
            Decision Trace
        </h2>

        <div id="traceResult">

            No decision trace loaded.

        </div>

    </div>


</div>


<div class="footer">

    Resume Intelligence Engine
    &nbsp;•&nbsp;
    Temporal Reconciliation
    &nbsp;•&nbsp;
    Idempotent Audit Replay

</div>


<script>


// ============================================================
// INGEST EVENT
// ============================================================

async function ingestEvent() {

    try {

        const userId =
            document
                .getElementById("userId")
                .value
                .trim();


        const source =
            document
                .getElementById("source")
                .value
                .trim();


        const skills =
            document
                .getElementById("skills")
                .value
                .split(",")
                .map(
                    skill =>
                        skill.trim()
                )
                .filter(
                    skill =>
                        skill.length > 0
                );


        const confidence =
            parseFloat(
                document
                    .getElementById(
                        "confidence"
                    )
                    .value
            );


        const response =
            await fetch(
                "/events",
                {

                    method: "POST",

                    headers: {

                        "Content-Type":
                            "application/json"

                    },

                    body:
                        JSON.stringify({

                            source:
                                source,

                            user_id:
                                userId,

                            timestamp:
                                new Date()
                                    .toISOString(),

                            skills:
                                skills,

                            confidence_score:
                                confidence

                        })

                }
            );


        const data =
            await response.json();


        document
            .getElementById(
                "eventResult"
            )
            .textContent =
                JSON.stringify(
                    data,
                    null,
                    2
                );


        document
            .getElementById(
                "auditUser"
            )
            .value =
                userId;


        await loadAudit();


    } catch (error) {

        document
            .getElementById(
                "eventResult"
            )
            .textContent =
                "Error: " +
                error.message;

    }

}


// ============================================================
// LOAD AUDIT
// ============================================================

async function loadAudit() {

    try {

        const userId =
            document
                .getElementById(
                    "auditUser"
                )
                .value
                .trim();


        if (!userId) {

            return;

        }


        const response =
            await fetch(
                "/audit/" +
                encodeURIComponent(
                    userId
                )
            );


        const data =
            await response.json();


        document
            .getElementById(
                "auditResult"
            )
            .textContent =
                JSON.stringify(
                    data,
                    null,
                    2
                );


        displaySkills(data);

        displayTrace(data);


    } catch (error) {

        document
            .getElementById(
                "auditResult"
            )
            .textContent =
                "Error: " +
                error.message;

    }

}


// ============================================================
// DISPLAY SKILLS
// ============================================================

function displaySkills(data) {

    const container =
        document
            .getElementById(
                "skillsResult"
            );


    container.innerHTML = "";


    const skills =
        data.final_state &&
        data.final_state.skills
            ? data.final_state.skills
            : [];


    if (
        skills.length === 0
    ) {

        container.textContent =
            "No skills found.";

        return;

    }


    skills.forEach(
        skill => {

            const element =
                document
                    .createElement(
                        "span"
                    );


            element.className =
                "skill";


            element.textContent =
                skill;


            container.appendChild(
                element
            );

        }
    );

}


// ============================================================
// DISPLAY DECISION TRACE
// ============================================================

function displayTrace(data) {

    const container =
        document
            .getElementById(
                "traceResult"
            );


    container.innerHTML = "";


    const trace =
        data.decision_trace ||
        [];


    if (
        trace.length === 0
    ) {

        container.textContent =
            "No decision trace.";

        return;

    }


    trace.forEach(
        item => {

            const element =
                document
                    .createElement(
                        "div"
                    );


            element.className =
                "trace";


            if (
                item.action ===
                "conflicted"
            ) {

                element.className +=
                    " conflict";

            }


            element.innerHTML =

                "<span class='agent'>" +

                item.agent +

                "</span>" +

                " → " +

                item.action +

                "<br>" +

                "<small>" +

                (
                    item.reason ||
                    "No conflict"
                ) +

                " | " +

                item.timestamp +

                "</small>";


            container.appendChild(
                element
            );

        }
    );

}


// ============================================================
// LOAD AUDIT ON PAGE LOAD
// ============================================================

window.onload =
    function() {

        loadAudit();

    };


</script>


</body>

</html>
""".trimIndent()
