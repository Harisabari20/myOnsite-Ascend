# Multi-Agent Resume Intelligence Engine

A local Kotlin backend that ingests resume-related skill events from multiple sources (`job_seeker`, `linkedin`, `hr_portal`), reconciles conflicting claims through three deterministic agents, and produces an auditable final state per user.

## Architecture

State is **never** mutated incrementally. Every read recomputes state by:

1. Gathering all stored events for a user (or selected event IDs for replay)
2. Sorting by timestamp, with event ID as tiebreaker
3. Folding sequentially through three pure agents:
   - **Extractor** — trims, deduplicates raw skill strings (`skills_v1`)
   - **Validator** — maps skills through a hardcoded taxonomy (`skills_v2`); unknown skills are kept and flagged
   - **Comparator** — merges into running reconciled state with deterministic conflict resolution

### Conflict resolution priority

When two events claim the same normalized skill differently:

1. **Confidence** — if `|score_a - score_b| > 0.2`, higher confidence wins (`confidence_conflict`)
2. **Timestamp** — otherwise, later timestamp wins (`timestamp_conflict`)
3. **Source reliability** — otherwise, `hr_portal` (3) > `linkedin` (2) > `job_seeker` (1) (`source_reliability_conflict`)

### Idempotency

Each event gets a deterministic SHA-256 ID from its canonical content (`source + user_id + timestamp + sorted skills + confidence_score`). Duplicate IDs are silently ignored.

## Prerequisites

- **JDK 17+** required to run the compiled app
- **JDK 21 recommended for building** — Kotlin 2.1 does not yet support JDK 25 as a compiler host
- No global Gradle or Kotlin install required — the Gradle Wrapper is included

This project ships with `gradle.properties` pointing at Android Studio's bundled JDK 21. If builds fail with a Java toolchain error, set:

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
```

Or install [Eclipse Temurin JDK 21](https://adoptium.net/) and point `JAVA_HOME` there.

Verify Java:

```powershell
java -version
```

## Setup

```powershell
cd D:\Resume_intel_engine
.\gradlew.bat build
```

## Run the HTTP server

```powershell
.\gradlew.bat run
```

Server listens on `http://localhost:8080`. Optional port:

```powershell
.\gradlew.bat run --args="--port=9090"
```

## Bulk-load a fixture

```powershell
.\gradlew.bat run --args="--fixture fixtures/01_basic.json"
```

Available fixtures:

| File | Scenario |
|------|----------|
| `fixtures/01_basic.json` | Clean multi-source ingestion, no conflicts |
| `fixtures/02_duplicate_event.json` | Same event repeated 3× |
| `fixtures/03_late_event.json` | Out-of-order timestamps |
| `fixtures/04_conflicting_sources.json` | All three conflict resolution paths |
| `fixtures/05_malformed_field.json` | Invalid payloads rejected with 400 |

## API examples

### POST /events

```powershell
curl -X POST http://localhost:8080/events `
  -H "Content-Type: application/json" `
  -d "{\"source\":\"linkedin\",\"user_id\":\"alice\",\"timestamp\":\"2026-01-15T12:00:00Z\",\"skills\":[\"Python\",\"ReactJS\"],\"confidence_score\":0.85}"
```

### GET /audit/{user_id}

```powershell
curl http://localhost:8080/audit/alice
```

### POST /events/replay

```powershell
curl -X POST http://localhost:8080/events/replay `
  -H "Content-Type: application/json" `
  -d "{\"event_ids\":[\"<event_id_1>\",\"<event_id_2>\"]}"
```

## Run tests

```powershell
.\gradlew.bat test
```

Tests cover idempotency, late event ordering, conflict resolution, replay determinism, and malformed input rejection.

## Project layout

```
src/main/kotlin/
  Main.kt                    # CLI + server entry point
  model/Event.kt             # Domain models + SHA-256 ID generation
  taxonomy/SkillTaxonomy.kt  # Hardcoded skill normalization map
  store/EventStore.kt        # In-memory event store
  agents/                    # Extractor, Validator, Comparator
  engine/ReconciliationEngine.kt  # Sort-and-fold core
  server/Server.kt           # Ktor HTTP endpoints
```
