# Dual-Domain Spring Batch Hybrid RAG Ingestion Pipeline

A local-first, fault-tolerant **Spring Batch ETL ingestion service** (`rag-ingestion`, port `4040`) built with **Java**,
**Spring Boot**, **Spring Batch**, and **Spring AI** that ingests **Spring Boot Documentation** (`SPRING_BOOT_DOCS`) and
**Board Game Rules** (`BOARD_GAME_RULES`) into isolated **PostgreSQL `pgvector`** tables and **Apache Lucene** lexical
indexes[cite: 1, 22].

---

## Architecture

Save the architecture diagram as `docs/images/architecture.png` in your repository so GitHub renders it automatically
below:

![Modular Decision RAG Architecture](docs/images/RAG_Ingestion_Spring_Batch.png)

---

## Key Features & Pipeline Design

* **REST Job Control Endpoints:**
    * Start a job: `POST http://localhost:4040/api/ingestion/jobs/start` with payload
      `{"ingestionType": "SPRING_BOOT_DOCS" | "BOARD_GAME_RULES", "requestLabel": "..."}`[cite: 21, 22].
    * Stop a running job: `POST http://localhost:4040/api/ingestion/jobs/stop` with payload
      `{"ingestionType": "SPRING_BOOT_DOCS" | "BOARD_GAME_RULES", "reason": "..."}`[cite: 21, 22].
    * Get job execution status:** `GET http://localhost:4040/api/ingestion/jobs/{executionId}`.
      Use the `executionId` returned by the start response; do not derive it from `requestLabel`.
      Poll while `status` is `STARTING`, `STARTED`, or `STOPPING`. An unknown ID returns HTTP 404. The response includes
      `startTime` and `endTime` when available. `endTime` is `null`
      while the execution is still running; use `status` to determine whether it has
      reached a terminal state.
* **Incremental Fingerprint Tracking (`file_ingestion_record`):**
    * `FileIngestionTrackingQueryService` checks file fingerprints (`relative_path`, `last_modified_at`,
      `file_size_bytes`) and `IngestionStatus` (`PROCESSING`, `COMPLETED`, `FAILED`) in PostgreSQL so `ItemReader`s only emit new or modified
      files[cite: 12, 13, 15, 20, 21].
* **Dual-Domain ETL Lanes:**
    * **Spring Boot Docs (`SPRING_BOOT_DOCS`):** Reads `.pdf`, `.docx`, `.txt`, and `.adoc` files via
      `TikaDocumentReader`, splits with `TokenTextSplitter`, runs `DocumentDecisionFilterItemProcessor` (`yes_no` filter
      via local Ollama `d1-omni:600m` using `StructuredTaskScope` virtual threads and `@ConcurrencyLimit(1)`), and
      writes chunks to `public.spring_doc_vectors` and Lucene (`.../lucene/spring-docs`)[cite: 1, 4, 5, 22].
    * **Board Game Rules (`BOARD_GAME_RULES`):** Reads rulebook files, runs `DocumentDecisionFilterItemProcessor`
      (`yes_no` filter via `d1-omni:600m` with `score` omitted so edge-case rules are not penalized), and writes chunks
      to `public.board_game_vectors` and Lucene (`.../lucene/board-games`)[cite: 1, 21, 22].
* **Resilience, Retries & Lifecycle Listeners:**
    * Configured with step-level `RetryPolicy` (`IngestionRetryListener`), `SkipPolicy`, `FileIngestionTrackingListener`
      (`beforeProcess` -> `PROCESSING`, `afterWrite` -> `COMPLETED`, `onSkip` -> `FAILED`), and
      `IngestionJobExecutionListener` (cleans up remaining `PROCESSING` records to `FAILED` on `STOPPED`, `FAILED`, or
      `ABANDONED` jobs)[cite: 9, 14, 17, 18, 19, 21].
* **Observability & Telemetry:**
    * Exposes `/actuator/health`, `/actuator/info`, and `/actuator/metrics` along with Micrometer timers/counters and
      OpenTelemetry OTLP logs, traces, and metrics (`http://localhost:4318`) for the Grafana LGTM
      stack[cite: 1, 4, 7, 21, 22].

---
NOTE:
> Vector-store and Lucene updates are performed sequentially and are not an atomic transaction. If a batch fails after
> one store has been updated, the indexes may temporarily differ. Re-run ingestion for the failed source so the writers
> can replace its entries; if they remain inconsistent, rebuild both indexes.
---

#### Responses and errors

Successful start and stop requests return `jobName`, `executionId`, `status`,
`requestLabel`, and `jobIngestionRequestId`. `stopReason` is `null` for a start
response and contains the submitted reason for a stop response. `stopSignalAccepted`
is `false` for start responses and `true` when Spring Batch accepts a stop signal.
A successful stop response means the signal was accepted; it does not guarantee
that the job has fully stopped yet.

The status response includes `startTime` and `endTime` when available. `endTime`
is `null` while the execution is still running; use `status` to determine whether
it has reached a terminal state.

Job-state conflicts return HTTP `409` with a Problem Detail `code` of
`INGESTION_JOB_ALREADY_RUNNING` or `INGESTION_JOB_NOT_STOPPABLE`.
Invalid request data returns HTTP `400` with code `INVALID_INGESTION_REQUEST`
(and an `errors` object for field validation failures), or
`INVALID_REQUEST_BODY` for a missing or malformed body. Responses also include
a timestamp and include a trace ID when an active trace is available.

An unknown execution ID returns HTTP `404` with code
`INGESTION_JOB_EXECUTION_NOT_FOUND`:

```json
{
  "type": "about:blank",
  "title": "Ingestion job execution not found",
  "status": 404,
  "detail": "No ingestion execution found with ID [123].",
  "code": "INGESTION_JOB_EXECUTION_NOT_FOUND",
  "timestamp": "2026-12-12T06:25:00Z",
  "traceId": "optional-when-a-trace-is-active"
}
```

The `traceId` is omitted when no active trace is available. Clients should use
the stable `code` rather than matching the human-readable `detail`.
---

## API Examples

### Start a Job (`BOARD_GAME_RULES`)

```bash
curl -X POST http://localhost:4040/api/ingestion/jobs/start \
  -H "Content-Type: application/json" \
  -d '{
    "ingestionType": "BOARD_GAME_RULES",
    "requestLabel": "game-rules"
  }'