# Modular Decision RAG (`modular-decision-rag`)

A dual-domain Retrieval-Augmented Generation (RAG) service built with **Java 25+ / Spring Boot 4 / Spring AI 2.1** that
combines **Hybrid Search** (`pgvector` + Apache Lucene with Reciprocal Rank Fusion), **domain-specific query
transformations**, **Spring AI Decision Model (`d1-omni:600m`) filtering and reranking**, **JDBC Session Memory**, and
**provider-enforced Structured Outputs** running locally on **Ollama**[cite: 1, 5, 9, 10].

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
    * `SimpleLoggerAdvisor` and OpenTelemetry (`OTLP` HTTP export on port `4318`) capture structured logs, distributed
      traces, and metrics.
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
      (`.entity(AssistantResponse.class)`), and saves the turn to session history[cite: 1, 5, 6, 7, 9, 10].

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
| **Output Format**     | `AssistantResponse` (Provider-validated JSON schema)                             | `AssistantResponse` (Provider-validated JSON schema)[cite: 1, 5, 6, 7, 8, 9, 10] |

---

## API Usage Examples

### 1. Ask a Board Game Rules Question

```bash
curl -X POST http://localhost:4041/api/assistant/games/ask \
  -u <username>:<password> \
  -H "Content-Type: application/json" \
  -d '{
    "gameId": "Burger Battle",
    "question": "What is the maximum number of protection cards I can have active at once, and what happens if someone plays '\''Get Outta Here'\'' to bounce a '\''Burger Bomb'\'' at a player who has a '\''Burger Force Field'\''?"
  }'
```

### 2. Ask a Spring Boot Documentation Question

```bash
curl -X POST http://localhost:4041/api/assistant/springdocs/ask \
  -u <username>:<password> \
  -H "Content-Type: application/json" \
  -d '{
    "question": "My app works fine when I start it, but after running for a few hours it gets really slow. Is there some way I can see what’s going on inside it?"
  }'
```

### Response Payload (`AssistantResponse`)

```json
{
  "answer": "..."
}
```

---

## Tech Stack & Local Models

* **Runtime & Framework:** Java 25/27, Spring Boot 4, Spring AI 2.1 (`RetrievalAugmentationAdvisor`, `DecisionModel`,
  `SessionAdvisors`, Structured Outputs)
* **Security:** Spring Security (`@AuthenticationPrincipal UserDetails` for per-user session isolation)
* **Vector Store:** PostgreSQL with `pgvector` (`768` dimensions, `HNSW` index, `COSINE_DISTANCE`)
* **Lexical Search:** Apache Lucene (domain-isolated local indexes)
* **Local LLM Runtime (`Ollama` @ `http://localhost:11434`):**
    * **Chat & Query Transformation:** `llama3.2`
    * **Embeddings:** `nomic-embed-text-v2-moe` (`768`-dim)
    * **Decision Filtering & Reranking:** `d1-omni:600m`
* **Observability:** Spring Boot Actuator, Micrometer, OpenTelemetry (`OTLP` HTTP export on port
  `4318`)[cite: 1, 5, 6, 9, 10]

---

## Project Structure

```text
modular-decision-rag/
├── docs/
│   └── images/
│       └── architecture.png                                  # Architecture diagram rendered above
├── src/
│   └── main/
│       ├── java/com/rag/decision/
│       │   ├── modular/
│       │   │   └── config/
│       │   │       ├── common/
│       │   │       │   ├── ChatClientConfig.java                             # JDBC SessionAdvisors + WindowCompactionStrategy + Logger
│       │   │       │   ├── HybridDocumentRetriever.java                      # pgvector + Lucene RRF fusion per query
│       │   │       │   └── ReciprocalRankFusionPreservingDocumentJoiner.java # Cross-query deduplication by Document ID
│       │   │       ├── games/
│       │   │       │   └── BoardGameRagAdvisorConfig.java                    # Board games advisor wiring
│       │   │       ├── springdocs/
│       │   │       │   ├── SpringDocsRagAdvisorConfig.java                   # Spring docs advisor wiring
│       │   │       │   └── SpringDocHydeQueryTransformer.java                # Hypothetical document generator for Spring docs
│       │   │       └── rag/
│       │   │           ├── BoardGameRagProperties.java                       # @ConfigurationProperties("app.rag.board-games")
│       │   │           ├── SpringDocsRagProperties.java                      # @ConfigurationProperties("app.rag.spring-docs")
│       │   │           ├── RetrievalConfig.java
│       │   │           ├── QueryRewriteConfig.java
│       │   │           ├── QueryExpansionConfig.java
│       │   │           ├── DecisionFilterConfig.java
│       │   │           ├── DecisionRerankerConfig.java
│       │   │           └── PromptResources.java
│       │   └── ollama/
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
   ```bash
   ollama pull llama3.2
   ollama pull nomic-embed-text-v2-moe
   ollama pull d1-omni:600m
   ```

2. **Start PostgreSQL (`pgvector`) & Observability stack:**
   Ensure PostgreSQL is running on `localhost:5432` with database `rag_ingestion` (`user` / `secret`) and tables
   `board_game_vectors` and `spring_doc_vectors` populated by your ingestion pipeline.

3. **Verify Lucene index paths in `application.yaml`:**
   ```yaml
   app:
     lucene:
       board-games:
         index-path: D:/board-game-buddy-rules/rag-indexes/lucene/board-games
       spring-docs:
         index-path: D:/board-game-buddy-rules/rag-indexes/lucene/spring-docs
   ```

4. **Run the application:**
   ```bash
   ./gradlew bootRun
   ```
   The service starts on **`http://localhost:4041`**.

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

## Design Decisions

* **Why no `joiner-top-k` cap?** `HybridDocumentRetriever` already fuses `pgvector` and Lucene hits via RRF per query
  (`retrieverTopK` = `4` or `5`). Deduplicating by `Document::getId` without truncating ensures multi-part questions
  retain all distinct candidate chunks before `d1-omni:600m` scores them against the live user query.
* **Why `DecisionDocumentFilter` only on `spring-docs`?** Board game queries are strictly scoped at retrieval time via
  metadata filters (`documentType = RULEBOOK` and normalized `gameId`), whereas Spring documentation spans multiple
  modules where cross-topic noise is higher[cite: 9, 10].
* **Why `WindowCompactionStrategy` without `CompressionQueryTransformer`?** `SessionAdvisors` retains the last 10 turns
  (compacting every 20 turns) so `llama3.2` maintains conversational awareness during answer generation without adding
  an extra ~10s query-rewriting LLM call before retrieval.