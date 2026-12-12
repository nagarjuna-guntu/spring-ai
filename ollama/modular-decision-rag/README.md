# Modular Decision RAG (`modular-decision-rag`)

A dual-domain Retrieval-Augmented Generation (RAG) service built with **Java 27 / Spring Boot 4 / Spring AI 2.1** that
combines **Hybrid Search** (`pgvector` + Apache Lucene with Reciprocal Rank Fusion), **domain-specific query
transformations**, **Spring AI Decision Model (`d1-omni:600m`) filtering and reranking**, **JDBC Session Memory**, and
**provider-enforced Structured Outputs** running locally on **Ollama**.

---

## Architecture

![Modular Decision RAG Architecture](docs/images/desicion_modular_RAG.png)

### End-to-End Request Flow

1. **REST Controller & Domain Service Entry (`web` & `domain`)**
    * **`POST /api/assistant/games/ask`** (`BoardGameAssistantController` -> `BoardGameService`): Authenticates the user
      (`@AuthenticationPrincipal UserDetails`), normalizes `gameId` (e.g., `"Burger Battle"` -> `"burger_battle"`),
      builds the metadata filter `documentType = 'RULEBOOK' AND gameId = '<normalized_id>'`, and scopes session memory
      per user + game (`sessionIdFactory.forBoardGame(...)`).
    * **`POST /api/assistant/springdocs/ask`** (`SpringDocsAssistantController` -> `SpringDocsService`): Authenticates
      the user, sets the metadata filter `documentType = 'SPRING_BOOT_DOC'`, and scopes session memory per user
      (`sessionIdFactory.forSpringDocs(...)`).
2. **Session Memory & Observability (`ChatClientConfig`)**
    * `SessionAdvisors` persists conversation history via JDBC (`SessionService`) and applies bounded sliding-window
      compaction (`TurnCountTrigger(20)` + `WindowCompactionStrategy(lastTurns = 10)`).
    * `SimpleLoggerAdvisor` logs requests; OpenTelemetry exporters are configured for logs, distributed traces, and
      metrics via OTLP HTTP on port `4318` (an OTLP receiver is optional).
3. **Domain-Specific RAG Pipelines (`RetrievalAugmentationAdvisor`)**
    * **Board Games (`boardGameRagAdvisor`)**: Rewrites queries via `RewriteQueryTransformer` using an externalized
      prompt (`prompts/board-games/rewrite-query.st`) to preserve exact card names, phases, and numbers; runs hybrid
      retrieval (`retrieverTopK = 4`), deduplicates across queries without an early cap, and reranks top chunks via
      `DecisionDocumentReranker` (`topK = 3`).
    * **Spring Docs (`springDocRagAdvisor`)**: Expands queries via `HydeQueryExpander` (`originalQuery` +
      `SpringDocHydeQueryTransformer`); runs hybrid retrieval (`retrieverTopK = 5`), deduplicates across queries without
      an early cap, evaluates safety/relevance via `DecisionDocumentFilter`, and reranks top chunks via
      `DecisionDocumentReranker` (`topK = 4`).
4. **Grounded Structured Output**
    * `ContextualQueryAugmenter` (`allowEmptyContext = true`) injects the selected chunks into the domain system prompt,
      generates the response using `llama3.2` with schema-validated structured output
      (`.entity(AssistantResponse.class)`), and saves the turn to session history.

---

## Domain Pipeline Comparison

| Stage                 | `board-games` (`boardGameRagAdvisor`)                                            | `spring-docs` (`springDocRagAdvisor`)                                            |
|:----------------------|:---------------------------------------------------------------------------------|:---------------------------------------------------------------------------------|
| **Endpoint**          | `POST /api/assistant/games/ask`                                                  | `POST /api/assistant/springdocs/ask`                                             |
| **Metadata Filter**   | `documentType = RULEBOOK AND gameId = <normalized>`                              | `documentType = SPRING_BOOT_DOC`                                                 |
| **Session Scope**     | `user + gameId` (`RagSessionIdFactory#forBoardGame`)                             | `user` (`RagSessionIdFactory#forSpringDocs`)                                     |
| **Pre-Retrieval**     | `RewriteQueryTransformer` (`prompts/board-games/rewrite-query.st`)               | `HydeQueryExpander` (`original` + `SpringDocHydeQueryTransformer`)               |
| **Hybrid Retrieval**  | `pgvector` (`board_game_vectors`) + Lucene RRF (`retrieverTopK = 4`)             | `pgvector` (`spring_doc_vectors`) + Lucene RRF (`retrieverTopK = 5`)             |
| **Document Joiner**   | `ReciprocalRankFusionPreservingDocumentJoiner` (deduplicates by `docId`, no cap) | `ReciprocalRankFusionPreservingDocumentJoiner` (deduplicates by `docId`, no cap) |
| **Decision Filter**   | *Disabled* (already scoped by `gameId` & `RULEBOOK`)                             | `DecisionDocumentFilter` (`d1-omni:600m`, `dropDocsOnFail = false`)              |
| **Decision Reranker** | `DecisionDocumentReranker` (`d1-omni:600m`, `topK = 3`, `minScore = 0.50`)       | `DecisionDocumentReranker` (`d1-omni:600m`, `topK = 4`, `minScore = 0.50`)       |
| **Output Format**     | `AssistantResponse` (Provider-validated JSON schema)                             | `AssistantResponse` (Provider-validated JSON schema)                            |

---

## API Usage Examples

| Assistant | Purpose | Method and path | Required request fields |
|:---|:---|:---|:---|
| Board games | Ask questions about a specific game's rules; `gameId` scopes retrieval to that game's rulebook. | `POST /api/assistant/games/ask` | `gameId` and `question` (both non-empty strings) |
| Spring Docs | Ask questions about Spring Boot documentation. | `POST /api/assistant/springdocs/ask` | `question` (non-empty string) |

For local development, the in-memory demo accounts are `player1` / `user` and `player2` / `user`; enter either pair when
the PowerShell examples prompt for credentials. These hard-coded accounts are not production authentication—replace
them with an appropriate security configuration before exposing the service.

### 1. Ask a Board Game Rules Question

```powershell
$credential = Get-Credential
$authBytes = [Text.Encoding]::ASCII.GetBytes(
    "$($credential.UserName):$($credential.GetNetworkCredential().Password)"
)
$headers = @{ Authorization = "Basic $([Convert]::ToBase64String($authBytes))" }
$body = @{
    gameId = 'Burger Battle'
    question = "What is the maximum number of protection cards I can have active at once, and what happens if someone plays 'Get Outta Here' to bounce a 'Burger Bomb' at a player who has a 'Burger Force Field'?"
} | ConvertTo-Json

$request = @{
    Uri = 'http://localhost:4041/api/assistant/games/ask'
    Method = 'Post'
    Headers = $headers
    ContentType = 'application/json'
    Body = $body
}
Invoke-RestMethod @request
```

### 2. Ask a Spring Boot Documentation Question

```powershell
$credential = Get-Credential
$authBytes = [Text.Encoding]::ASCII.GetBytes(
    "$($credential.UserName):$($credential.GetNetworkCredential().Password)"
)
$headers = @{ Authorization = "Basic $([Convert]::ToBase64String($authBytes))" }
$body = @{
    question = "My app works fine when I start it, but after running for a few hours it gets really slow. Is there some way I can see what's going on inside it?"
} | ConvertTo-Json

$request = @{
    Uri = 'http://localhost:4041/api/assistant/springdocs/ask'
    Method = 'Post'
    Headers = $headers
    ContentType = 'application/json'
    Body = $body
}
Invoke-RestMethod @request
```

### Response Payload (`AssistantResponse`)

The following illustrative response shows the shape returned by either assistant; the generated answer depends on the
question and retrieved documents.

```json
{
  "answer": "Spring Boot Actuator can help you inspect a running application. Review the available health and metrics information to investigate where the slowdown may be coming from."
}
```

### Conversation Memory

The application creates session IDs from the authenticated user's username, so requests do not need to include a
`sessionId`. Spring Docs conversations are scoped per user; board-game conversations are scoped per user and `gameId`,
so questions about different games use separate histories.

---

## Tech Stack & Local Models

* **Runtime & Framework:** Java 27, Spring Boot 4, Spring AI 2.1 (`RetrievalAugmentationAdvisor`, `DecisionModel`,
  `SessionAdvisors`, Structured Outputs)
* **Security:** Spring Security (`@AuthenticationPrincipal UserDetails` for per-user session isolation)
* **Vector Store:** PostgreSQL with `pgvector` (`768` dimensions, `HNSW` index, `COSINE_DISTANCE`)
* **Lexical Search:** Apache Lucene (domain-isolated local indexes)
* **Local LLM Runtime (`Ollama` @ `http://localhost:11434`):**
    * **Chat & Query Transformation:** `llama3.2`
    * **Embeddings:** `nomic-embed-text-v2-moe` (`768`-dim)
    * **Decision Filtering & Reranking:** `d1-omni:600m`
* **Observability:** Spring Boot Actuator, Micrometer, OpenTelemetry (`OTLP` HTTP export on port
  `4318`)

---

## Project Structure

```text
modular-decision-rag/
├── docs/
│   └── images/
│       └── desicion_modular_RAG.png                           # Architecture diagram rendered above
├── src/
│   └── main/
│       ├── java/com/rag/decision/
│       │   └── modular/
│       │       ├── config/
│       │       │   ├── common/
│       │       │   │   ├── ChatClientConfig.java                             # JDBC SessionAdvisors + WindowCompactionStrategy + Logger
│       │       │   │   ├── HybridDocumentRetriever.java                      # pgvector + Lucene RRF fusion per query
│       │       │   │   └── ReciprocalRankFusionPreservingDocumentJoiner.java # Cross-query deduplication by Document ID
│       │       │   ├── games/
│       │       │   │   └── BoardGameRagAdvisorConfig.java                    # Board games advisor wiring
│       │       │   ├── springdocs/
│       │       │   │   ├── SpringDocsRagAdvisorConfig.java                   # Spring docs advisor wiring
│       │       │   │   └── SpringDocHydeQueryTransformer.java                # Hypothetical document generator for Spring docs
│       │       │   └── rag/
│       │       │       ├── BoardGameRagProperties.java                       # @ConfigurationProperties("app.rag.board-games")
│       │       │       ├── SpringDocsRagProperties.java                      # @ConfigurationProperties("app.rag.spring-docs")
│       │       │       ├── RetrievalConfig.java
│       │       │       ├── QueryRewriteConfig.java
│       │       │       ├── QueryExpansionConfig.java
│       │       │       ├── DecisionFilterConfig.java
│       │       │       ├── DecisionRerankerConfig.java
│       │       │       └── PromptResources.java
│       │       ├── domain/
│       │       │   ├── RagSessionIdFactory.java                              # User & domain-scoped session ID generator
│       │       │   ├── games/
│       │       │   │   └── BoardGameService.java                             # Filter builder + boardGameRagAdvisor invocation
│       │       │   └── springdocs/
│       │       │       └── SpringDocsService.java                            # Filter builder + springDocRagAdvisor invocation
│       │       └── web/
│       │           ├── AssistantResponse.java                                # Structured output response DTO
│       │           ├── games/
│       │           │   ├── BoardGameAssistantController.java                 # POST /api/assistant/games/ask
│       │           │   └── BoardGameQuestion.java                            # Validated request + gameId normalizer
│       │           └── springdocs/
│       │               ├── SpringDocsAssistantController.java                # POST /api/assistant/springdocs/ask
│       │               └── SpringDocsQuestion.java                           # Validated request DTO
│       └── resources/
│           ├── application.yaml
│           └── prompts/
│               ├── board-games/
│               │   ├── rewrite-query.st
│               │   ├── reranker-text.st
│               │   ├── reranker-yes.st
│               │   └── reranker-no.st
│               └── spring-docs/
│                   ├── reranker-text.st
│                   ├── reranker-yes.st
│                   └── reranker-no.st
├── build.gradle
├── settings.gradle
└── README.md
```

---

## Prerequisites & Local Setup

1. **Pull required Ollama models:**
   ```powershell
   ollama pull llama3.2
   ollama pull nomic-embed-text-v2-moe
   ollama pull d1-omni:600m
   ```
   Ensure Ollama is running and reachable at `http://localhost:11434`. Start the Ollama app, or run `ollama serve` in a
   separate terminal if the service is not already running. Check which models are available with:
   ```powershell
   (Invoke-RestMethod -Uri 'http://localhost:11434/api/tags').models.name
   ```
   Confirm the list includes `llama3.2`, `nomic-embed-text-v2-moe`, and `d1-omni:600m` before starting the assistant.

2. **Start PostgreSQL with `pgvector` (required):**
   With Docker available, create the database using the same connection details configured in
   `src/main/resources/application.yaml` and `rag-ingestion/src/main/resources/application.yaml`:
   ```powershell
   docker run --name modular-rag-postgres --detach --restart unless-stopped --publish 5432:5432 --volume modular-rag-postgres-data:/var/lib/postgresql/data --env POSTGRES_DB=rag_ingestion --env POSTGRES_USER=user --env POSTGRES_PASSWORD=secret pgvector/pgvector:pg17
   ```

   The vector tables are not created automatically (`initialize-schema: false` in both applications). Connect to the
   database and create the extensions, tables, and cosine HNSW indexes expected by Spring AI:
   ```powershell
   docker exec -it modular-rag-postgres psql -U user -d rag_ingestion
   ```
   ```sql
   CREATE EXTENSION IF NOT EXISTS vector;
   CREATE EXTENSION IF NOT EXISTS hstore;
   CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

   CREATE TABLE IF NOT EXISTS public.board_game_vectors (
       id uuid DEFAULT uuid_generate_v4() PRIMARY KEY,
       content text,
       metadata json,
       embedding vector(768)
   );
   CREATE INDEX IF NOT EXISTS board_game_vectors_embedding_idx
       ON public.board_game_vectors USING HNSW (embedding vector_cosine_ops);

   CREATE TABLE IF NOT EXISTS public.spring_doc_vectors (
       id uuid DEFAULT uuid_generate_v4() PRIMARY KEY,
       content text,
       metadata json,
       embedding vector(768)
   );
   CREATE INDEX IF NOT EXISTS spring_doc_vectors_embedding_idx
       ON public.spring_doc_vectors USING HNSW (embedding vector_cosine_ops);
   ```
   The ingestion application initializes its Spring Batch and file-tracking tables at startup, and this assistant
   initializes its JDBC session tables. The two vector tables above are the database objects that must be provisioned
   explicitly. If using a local PostgreSQL installation instead of Docker, install the `pgvector` extension for its
   PostgreSQL version and run the SQL above as a role permitted to create extensions and tables.

3. **Ingest documents (required):**
   Run the appropriate ingestion job and confirm it completes before asking questions; see
   [Ingestion and Data Readiness](#ingestion-and-data-readiness).

4. **Verify Lucene index paths in `application.yaml`:**
   ```yaml
   app:
     lucene:
       board-games:
         index-path: D:/board-game-buddy-rules/rag-indexes/lucene/board-games
       spring-docs:
         index-path: D:/board-game-buddy-rules/rag-indexes/lucene/spring-docs
   ```

5. **Run the application:**
   ```powershell
   .\gradlew.bat bootRun
   ```
   The service starts on **`http://localhost:4041`**.

**Optional observability:** No observability stack is required for assistant queries. The application exposes Actuator
health, info, and metrics endpoints locally, while its OpenTelemetry exporters are configured to send logs, traces, and
metrics to an OTLP receiver at `http://localhost:4318`. Run an OTLP-compatible collector there to receive that telemetry;
otherwise, disable or reconfigure the OTLP exporters in `src/main/resources/application.yaml`.

---

## Ingestion and Data Readiness

`modular-decision-rag` serves queries; it does not ingest documents. Use the separate `rag-ingestion` project to populate
the PostgreSQL vector tables and Lucene indexes. The database must already contain the compatible pgvector tables:
both projects set `initialize-schema: false`. Configure the ingestion source paths in
`rag-ingestion/src/main/resources/application.yaml`, and keep its database and Lucene output paths aligned with this
project's `src/main/resources/application.yaml`.

| Domain | Source and ingestion job | Required retrieval metadata |
|:---|:---|:---|
| Spring Boot docs | Set `app.ingestion.spring-docs.root-directory` to the local documentation directory (configured by default as `D:/spring-boot/documentation/spring-boot-docs/src/docs/antora/modules/reference/pages`); supported files include `.pdf`, `.docx`, `.txt`, and `.adoc`. Launch `SPRING_BOOT_DOCUMENTATION`. | `documentType = SPRING_BOOT_DOC`; configured `framework` and `version` are also stored with each chunk. |
| Board-game rules | Set `app.ingestion.board-game-docs.input-directory` to the rulebook drop-off directory (configured by default as `D:/board-game-buddy-rules/ingest/dropoff`). Launch `BOARD_GAME_RULES`. | `documentType = RULEBOOK` and a normalized `gameId` matching the `gameId` sent to the games assistant. |

Start the service from `rag-ingestion` using its Gradle wrapper's `bootRun` task; it listens on port `4040`. Submit the
selected job to `POST /api/ingestion/jobs/start` with a `requestLabel` and matching `ingestionType`; the accepted values
are `SPRING_BOOT_DOCUMENTATION` and `BOARD_GAME_RULES`. Use the returned `executionId` with
`GET /api/ingestion/jobs/{executionId}` and wait for status `COMPLETED` before sending assistant queries. The ingestion
service writes to `public.spring_doc_vectors` / `public.board_game_vectors` and the configured Spring Docs / board-game
Lucene paths. Before querying, confirm the relevant vector table contains documents with the metadata above and its
corresponding Lucene index path is populated. Vector and Lucene writes are not atomic, so if ingestion fails, rerun the
source job and verify both indexes before relying on retrieval.

See [`rag-ingestion/README.md`](../rag-ingestion/README.md) for the ingestion API and pipeline details.

---

## Key Configuration (`application.yaml`)

```yaml
app:
  rag:
    board-games:
      query-rewrite:
        prompt-template: classpath:prompts/board-games/rewrite-query.st
        target-search-system: "hybrid vector store and Lucene keyword search index for board game rulebooks"
      retrieval:
        retriever-top-k: 4
      decision-reranker:
        concurrency-limit: 2
        enable-virtual-threads: true
        minimum-score: 0.50
        top-k: 3
        timeout: 2
        question:
          text: classpath:prompts/board-games/reranker-text.st
          when-yes: classpath:prompts/board-games/reranker-yes.st
          when-no: classpath:prompts/board-games/reranker-no.st

    spring-docs:
      expansion:
        include-original: true
      retrieval:
        retriever-top-k: 5
      decision-filter:
        drop-docs-on-fail: false
        concurrency-limit: 2
        enable-virtual-threads: true
        timeout: 2
        policy:
          injection: 0.80
          contradiction: 0.75
          relevance: 0.45
          evidence: 0.55
      decision-reranker:
        concurrency-limit: 2
        enable-virtual-threads: true
        minimum-score: 0.50
        top-k: 4
        timeout: 2
        question:
          text: classpath:prompts/spring-docs/reranker-text.st
          when-yes: classpath:prompts/spring-docs/reranker-yes.st
          when-no: classpath:prompts/spring-docs/reranker-no.st
```

---

## Troubleshooting

| Symptom | Likely cause | Check and fix |
|:---|:---|:---|
| `401 Unauthorized` | Missing or invalid demo credentials. | Use `player1` / `user` or `player2` / `user` in the local API examples; replace these development-only accounts before production use. |
| Connection refused at `localhost:11434` | Ollama is not running or is listening elsewhere. | Start the Ollama app (or run `ollama serve`), then verify the service at `http://localhost:11434` as described in [Prerequisites & Local Setup](#prerequisites--local-setup). |
| Model-not-found error | A configured Ollama model has not been downloaded. | Run the `ollama pull` commands in [Prerequisites & Local Setup](#prerequisites--local-setup) and confirm the models appear in `/api/tags`. |
| PostgreSQL connection or vector-store error | PostgreSQL is unavailable, the connection settings do not match, or the pgvector schema is missing. | Check that `localhost:5432` is reachable and the database credentials match `application.yaml`; verify the `vector` extension and required vector tables are provisioned as shown above. |
| Answers lack relevant evidence or retrieval is empty | The ingestion job did not complete, or the assistant is using different database/index paths from ingestion. | Check the ingestion job status is `COMPLETED`, confirm the domain's vector table and Lucene index are populated, and align their configured paths; see [Ingestion and Data Readiness](#ingestion-and-data-readiness). |
| Board-game questions return no relevant rules | The request's `gameId` does not match the normalized `gameId` metadata in the ingested rulebook chunks. | Check the ingested metadata and send the matching `gameId` with the question. |

---

## Design Decisions

* **Why no `joiner-top-k` cap?** `HybridDocumentRetriever` already fuses `pgvector` and Lucene hits via RRF per query
  (`retrieverTopK` = `4` or `5`). Deduplicating by `Document::getId` without truncating ensures multi-part questions
  retain all distinct candidate chunks before `d1-omni:600m` scores them against the live user query.
* **Why `DecisionDocumentFilter` only on `spring-docs`?** Board game queries are strictly scoped at retrieval time via
  metadata filters (`documentType = RULEBOOK` and normalized `gameId`), whereas Spring documentation spans multiple
  modules where cross-topic noise is higher.
* **Why `WindowCompactionStrategy` without `CompressionQueryTransformer`?** `SessionAdvisors` retains the last 10 turns
  (compacting every 20 turns) so `llama3.2` maintains conversational awareness during answer generation without adding
  an extra ~10s query-rewriting LLM call before retrieval.