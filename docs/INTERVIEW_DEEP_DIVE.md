# Deep-Dive Technical Interview Guide

This guide contains **35+ high-signal, deep-dive interview questions and senior-level answers** grounded directly in the **Contract Intelligence & Compliance Assistant** codebase. Topics span **System Design & 1M-User Scaling**, **Concurrency**, **Data Consistency & Idempotency**, **Multi-Agent Orchestration**, **MCP**, **Hybrid RAG**, **Security & GenAI Guardrails**, and **Java/Spring Boot Observability**.

---

## Topic 1: System Design & Scaling to 1 Million Users

1. **Walk me through the capacity math for scaling this platform to 1 million users.**
   - *Answer*: With 1M registered users and ~10% DAU (**100,000 DAU**), peak concurrency in a 4-hour window yields ~500–1,000 RPS of general API traffic, ~30–50 RPS of LLM inference calls, and ~100,000 PDF uploads/day (~1.2/sec average, ~10/sec peak). At 5 contracts/user averaging 1 MB, object storage is ~5 TB (S3/MinIO). At ~50 chunks/doc across 5M docs, we have ~250M 768-dim vectors (~750 GB float32 RAM, reducible to ~190 GB with int8 scalar quantization in Qdrant).

2. **What are the first 3 architectural bottlenecks in the current single-node design, and how do you eliminate them?**
   - *Answer*:
     1. **Local Apache Lucene directory**: Local disk indices cannot be shared across horizontally scaled API pods. Replace with **OpenSearch / Elasticsearch** routed by `user_id`.
     2. **In-process `@Scheduled` Redis List poller**: A single-node list pop has no consumer-group crash recovery (`ACK`). Upgrade to **Kafka or Redis Streams (`XREADGROUP`/`XACK`)** with an autoscaling ingestion worker pool and dedicated OCR workers.
     3. **Single-node PostgreSQL & Qdrant**: Add **PgBouncer + Read Replicas** for `@Transactional(readOnly = true)` queries, monthly range partitioning on `audit_logs`/`messages`/`tool_invocations`, and a **Qdrant Distributed Cluster** sharded by `user_id`.

3. **Why did you start as a Modular Monolith instead of Microservices?**
   - *Answer*: Microservices introduce network hops, distributed transactions, and deployment overhead too early. By structuring clear package boundaries (`auth`, `document`, `rag`, `mcp`, `agents`, `admin`, `observability`) and using `DurableIngestionQueueService` + `McpToolProvider` interfaces, we can extract heavy workloads (ingestion workers, OCR, MCP servers) into standalone services when load demands it without rewriting business logic.

4. **How would you cut LLM inference costs and p95 latency at 1M-user scale?**
   - *Answer*: (1) **Semantic Caching** in Redis keyed by `(documentVersionId, normalizedQueryEmbedding)` so repeated questions on popular templates/agreements hit cache; (2) **Tiered Model Routing** (send `SIMPLE_QA` and metadata extraction to 8B/Flash models; send `COMPLIANCE_CHECK` and `DRAFTING` to frontier models); (3) **Token Quotas** (`AiQuotaService`) and **Sliding Window + Rolling Summary** (`AssistantService`) to cap prompt size.

5. **Why store raw PDFs/DOCX in MinIO/S3 instead of PostgreSQL `BYTEA`?**
   - *Answer*: Storing multi-megabyte BLOBs in PostgreSQL bloats WAL logs, slows backups/vacuums, and exhausts DB connection pools during streaming downloads. S3/MinIO stores binaries cheaply while PostgreSQL holds only metadata, `storage_key`, and `checksum_sha256`.

---

## Topic 2: Concurrency, Data Consistency & Idempotency

6. **How do you prevent a background ingestion worker from reading an uncommitted document row?**
   - *Answer*: `DocumentService.triggerIngestionAfterCommit(...)` uses `TransactionSynchronizationManager.registerSynchronization(...)` and enqueues the job inside `afterCommit()`. The Redis message is never published until PostgreSQL has durably committed `DocumentEntity` and `DocumentVersionEntity`.

7. **How is concurrency bounded during document ingestion spikes?**
   - *Answer*: `AsyncConfig` configures `documentIngestionExecutor` (`corePoolSize = 2`, `maxPoolSize = 6`, `queueCapacity = 50`), and `DurableIngestionQueueService` processes at most 5 jobs per 2-second poll cycle. Combined with Redis `ci:ingest:queue`, bursts are buffered cleanly in Redis rather than causing OOMs on the JVM.

8. **What happens if a worker crashes mid-ingestion? How is data consistency preserved?**
   - *Answer*: `DocumentEntity.searchable` stays `false` until parsing, metadata extraction, page saving, Qdrant indexing, and Lucene indexing all succeed. If an exception occurs, `DocumentIngestionService` marks the version `FAILED`. On retry (up to 3 attempts in `DurableIngestionQueueService` before moving to `ci:ingest:dlq`), `processSync` deletes partial pages (`deleteByDocumentVersionId`) and replaces chunks idempotently so no duplicate pages or vectors remain.

9. **How do you guarantee idempotency across uploads, retries, and admin bootstraps?**
   - *Answer*:
     - **Uploads**: `FileValidationService` computes SHA-256 (`checksum_sha256`) and `DocumentVersionRepository.findByDocumentIdAndChecksumSha256` checks duplicates.
     - **Retries / DLQ Requeue**: `DocumentIngestionService` cleans and overwrites pages/chunks per `versionId`.
     - **Startup**: `AdminBootstrapRunner` checks `findByEmailIgnoreCase` and `countByRoleIgnoreCase("ADMIN")` before inserting.

10. **Is your `TokenBucketRateLimiter` atomic across multiple backend pods? How would you harden it?**
    - *Answer*: Currently it uses Redis key read/write with a `ConcurrentHashMap` synchronized fallback. Across 50+ Kubernetes pods, a read-modify-write in Java has a small race window; for strict multi-pod atomicity at 1M scale, I would move the refill+consume logic into an **atomic Redis Lua script (`EVALSHA`)** executed in a single Redis round-trip.

11. **How do you enforce the single-`ADMIN` invariant under concurrent requests?**
    - *Answer*: `AdminBootstrapRunner` and `AdminService.updateUserRole(...)` run inside `@Transactional` methods checking `userRepository.countByRoleIgnoreCase("ADMIN") >= 1` before promoting a user. In production PostgreSQL, we can also pair this with a partial unique index (`CREATE UNIQUE INDEX uq_single_admin ON users ((1)) WHERE role = 'ADMIN'`) for database-level serialization.

12. **How do you handle a Redis outage without taking down the entire API?**
    - *Answer*: Every Redis-dependent component (`ResilientCacheService`, `TokenBucketRateLimiter`, `DurableIngestionQueueService`, `AiQuotaService`) injects `ObjectProvider<StringRedisTemplate>`, catches Redis connectivity exceptions, and degrades gracefully to in-memory `ConcurrentHashMap` structures and `@Async` execution.

---

## Topic 3: Multi-Agent Systems & Orchestration

13. **How does `SupervisorAgent` differ from a hardcoded chain of LLM calls?**
    - *Answer*: `SupervisorAgent` classifies the request (`SIMPLE_QA`, `CONTRACT_ANALYSIS`, `RISK_ASSESSMENT`, `COMPLIANCE_CHECK`, `AMENDMENT_DRAFTING`, `COMPARISON`), selectively activates only needed specialists, runs independent specialists in parallel, checks `evidenceSufficient` to trigger bounded retries/replanning, and enforces `ExecutionBounds` (max steps, max tool calls, max retries, timeout, no-progress detection).

14. **How do you prevent agents from hallucinating when a clause is missing from the contract?**
    - *Answer*: Every `SpecialistAgent` returns an `AgentResult` with `evidenceSufficient`, `confidence`, and `List<McpCitation>`. If retrieval returns insufficient passages, `SupervisorAgent` retries with refined scope up to `maxRetries` and otherwise instructs synthesis to explicitly state what is missing rather than fabricating terms.

15. **How does your chat maintain natural multi-turn context without exceeding the LLM context window?**
    - *Answer*: `AssistantService.buildSlidingWindowHistory(...)` keeps the most recent 6 turns verbatim and prepends a condensed **rolling summary** of earlier turns when a conversation grows beyond 6 messages.

16. **Why are Suggested Amendments never auto-applied to the contract?**
    - *Answer*: `DraftingAgent` generates advisory wording, obligation deltas, and assumptions persisted with `approvalStatus = PENDING`. Users must explicitly review and mark `APPROVED` or `REJECTED`—ensuring human-in-the-loop legal safety.

---

## Topic 4: Model Context Protocol (MCP)

17. **What problem does MCP solve in your architecture?**
    - *Answer*: Without MCP, every agent duplicates RAG search, database queries, and authorization checks. By encapsulating capabilities in 6 `McpToolProvider` servers (`DocumentMcpServer`, `RagMcpServer`, `RiskMcpServer`, `ComplianceMcpServer`, `RegulatoryMcpServer`, `DatabaseMcpServer`) behind `McpClientRegistry`, tools are discovered dynamically, access-controlled per `AgentRole`, and audited uniformly in `tool_invocations`.

18. **How do you prevent a specialist agent from calling an unauthorized tool?**
    - *Answer*: `McpClientRegistry` checks the caller's `AgentRole` against each tool's allowed roles before execution and throws an authorization error if a specialist attempts to invoke an out-of-scope tool.

---

## Topic 5: Hybrid RAG, Embeddings & Evaluation

19. **Why use Hybrid Search (Qdrant Dense + Lucene BM25) + RRF instead of dense vectors alone?**
    - *Answer*: Dense embeddings excel at semantic similarity (*"compensation on early exit"* ↔ *"severance"*), whereas BM25 excels at exact legal tokens (`Section 14.2`, `$250,000`, `California Labor Code`). Weighted Reciprocal Rank Fusion (`0.55` dense + `0.45` sparse, `k = 60`) merges both ranked lists without needing score normalization across incompatible scales.

20. **Why Parent-Child Chunking (`1600` chars parent / `550` chars child)?**
    - *Answer*: Large chunks dilute embedding vectors across multiple topics; small chunks lose legal exceptions/provisos (*"except as provided in..."*). Indexing child chunks and expanding to parent chunks at retrieval time gives both sharp recall and complete reasoning context.

21. **What does the Reranker do after RRF, and why is it configurable?**
    - *Answer*: `RERANKER_PROVIDER` supports `lexical-cross-scorer` (zero external cost, runs locally) and `cohere` (cross-encoder API). It re-scores the top RRF candidates against the exact query terms to boost precision at rank 1–3.

22. **How do you benchmark RAG quality quantitatively?**
    - *Answer*: `RagEvaluationService` (triggered via `POST /api/v1/rag/evaluate/cuad-sample`, Admin-only) evaluates 4 modes (`DENSE`, `BM25`, `HYBRID_RRF`, `HYBRID_RRF_RERANK`) using **Recall@K**, **MRR**, **NDCG@K**, and **Avg Latency (ms)**, saving runs in `evaluation_runs`.

23. **How does `ContractComparisonService` handle renumbered clauses?**
    - *Answer*: It pairs exact `clauseId` matches first, then runs `findBestSemanticMatch` using token-Jaccard similarity (`>= 0.30` same category, `>= 0.45` cross-category) so a clause moved from `Section 3` to `Section 7` is classified as `MODIFIED` instead of `REMOVED` + `ADDED`.

---

## Topic 6: Security, Auth, Rate Limiting & GenAI Guardrails

24. **Why store refresh tokens in `HttpOnly; SameSite=Strict` cookies instead of `localStorage`?**
    - *Answer*: Anything in `localStorage` is readable by injected JavaScript (XSS). Storing the rotated refresh token in an `HttpOnly; SameSite=Strict; Path=/api/v1/auth` cookie prevents XSS exfiltration while `SameSite=Strict` mitigates CSRF.

25. **How do you prevent users from using your chat endpoint as a free general-purpose ChatGPT?**
    - *Answer*: `AiGuardrailService` classifies and blocks off-topic general requests (e.g., `"Write a Python script"`, `"Who won the World Cup?"`), prompt-injection payloads, and system-prompt extraction attempts *before* invoking the LLM.

26. **How do you protect sensitive PII when using cloud LLMs (OpenAI/Gemini/Anthropic)?**
    - *Answer*: When `llm.provider != ollama`, `SupervisorAgent` passes retrieved evidence through `PromptSafetyUtils.redactPii(...)`, masking SSNs and 13–19 digit card/account numbers before the prompt leaves the network.

27. **How do you defend against IDOR and resource-ID enumeration?**
    - *Answer*: Every service method enforces `findByIdAndUserId(..., SecurityUtils.currentUserId())`. Additionally, `ResilientCacheService` negatively caches missing/unauthorized IDs (`30s` TTL) so repeated enumeration probes short-circuit before hitting PostgreSQL.

28. **What upload security checks are performed on PDFs and DOCX files?**
    - *Answer*: `FileValidationService` enforces a 25 MB limit, validates `%PDF-` / `PK` magic bytes (ignoring spoofed extensions), scans PDF bytes for `/JavaScript` and `/Launch` active content, and `DocumentParserService` rejects scanned image-only PDFs with a clear OCR diagnostic.

29. **How is Admin access isolated from regular users?**
    - *Answer*: `SecurityConfig` locks `/api/v1/admin/**`, `/actuator/prometheus`, `/actuator/metrics/**`, and `/actuator/info` to `hasRole("ADMIN")`, controllers enforce `@PreAuthorize("hasRole('ADMIN')")`, and the Next.js `/admin` route and sidebar link are hidden and guarded for non-admins.

---

## Topic 7: Java 17, Spring Boot, JPA & Production Observability

30. **Where could N+1 queries happen in this domain, and how did you prevent them?**
    - *Answer*: Listing documents with their latest version and metadata, or listing users with profiles in `/admin`, would trigger `1 + 2N` queries if fetched lazily per row. Instead, `DocumentService` and `AdminService` batch-fetch related entities and join them in memory using `Map<UUID, ...>`.

31. **How does `CorrelationIdFilter` help debug production incidents?**
    - *Answer*: It reads or generates `X-Request-Id` on every HTTP request, binds `requestId` and `userId` into SLF4J `MDC` for all downstream logs, returns `X-Request-Id` to the client, and increments `ci.http.errors` in Micrometer on 4xx/5xx responses.

32. **Why do your Micrometer metrics avoid putting `userId` or `documentId` in metric tags?**
    - *Answer*: Unbounded high-cardinality tags explode Prometheus time-series memory. `AiMetricsService` uses only bounded tags (`task_type`, `status`, `server_group`, `tool_name`, `provider`, `model`), while per-user attribution lives in PostgreSQL (`agent_executions`, `audit_logs`) and `AiQuotaService`.

33. **How do you make AI provider switching (Ollama ↔ OpenAI ↔ Gemini ↔ Anthropic) zero-code?**
    - *Answer*: `AiProviderConfig` reads `AiProviderProperties` (`app.ai.llm.provider`, `app.ai.embedding.provider`) and constructs the corresponding Spring AI `ChatModel` and `EmbeddingModel` primary beans at startup.

34. **How do you generate PDF reports cleanly in Java without headless Chromium?**
    - *Answer*: `ReportService.exportPdf(...)` uses Apache PDFBox 3 (`PDDocument`, `PDPageContentStream`) with word-wrapping, heading styling, and automatic multi-page pagination, keeping memory footprint small and eliminating browser dependencies.

35. **What happens if a user exceeds their daily AI token quota?**
    - *Answer*: `AiQuotaService.checkQuota(userId)` throws a `BadRequestException` before `SupervisorAgent` calls the LLM. An `ADMIN` can inspect each user's daily usage and reset quotas from `/admin`.
