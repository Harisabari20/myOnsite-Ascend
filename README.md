# myOnsite-Ascend
# Multi-Agent Resume Intelligence Engine

A local, deterministic, rule-based multi-agent resume reconciliation engine built with Kotlin.

The system processes resume events from multiple sources:

- `job_seeker`
- `linkedin`
- `hr_portal`

It validates, normalizes, reconciles, and audits resume skill information while handling duplicate, conflicting, late, and out-of-order events.

The engine is designed around **deterministic processing, temporal reconciliation, idempotent event handling, replayability, and complete auditability**.

---

## 1. Overview

Resume information can differ across multiple sources. A candidate may claim a skill on their resume while LinkedIn or an HR portal contains different or conflicting information.

This project provides a local multi-agent reconciliation engine that processes these events and determines a consistent final state.

The system contains three deterministic agents:

- **Extractor Agent** — extracts and normalizes skills from incoming events.
- **Validator Agent** — validates skills against a local skill taxonomy.
- **Comparator Agent** — compares skill evidence across different sources.

The engine supports:

- Event ingestion
- Input validation
- Skill normalization
- Multi-agent processing
- Versioned agent state
- Evidence tracking
- Conflict resolution
- Duplicate event handling
- Idempotent processing
- Late/out-of-order event handling
- Full event replay
- Partial event replay
- Deterministic reconciliation
- Audit and decision tracing
- Local REST API
- Automated testing

### Local-Only Design

This project operates entirely locally.

It does **not** use:

- External APIs
- Cloud services
- LLM APIs
- Machine learning models
- Databases
- Kafka
- RabbitMQ
- Kubernetes
- Microservices

All event processing, reconciliation, replay, and audit generation are performed locally.

---

# 2. Key Features

## Event Ingestion

Accepts resume update events containing:

- Event ID
- Source
- User ID
- Timestamp
- Skills
- Confidence score

Supported sources:

```text
job_seeker
linkedin
hr_portal
