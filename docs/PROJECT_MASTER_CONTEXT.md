# MASTER PROJECT CONTEXT: Contract Intelligence & Compliance Assistant

> **How to use this file with an LLM (e.g., Claude, ChatGPT, Gemini)**:
> Upload this single file to an LLM and say: *"Read this Master Project Context. Act as a Staff/Principal Engineer interviewer and ask me deep-dive technical, system design, concurrency, RAG, multi-agent, and security questions about how I built this project—or generate a comprehensive FAQ with model answers."*
> Everything in this document reflects the **exact** implemented codebase, architecture, security model, workflows, and scaling blueprint.

---

## 1. Executive Summary & Product Purpose
- **Project Name**: Contract Intelligence & Compliance Assistant (`ContractAI`)
- **Category**: Production-oriented B2C AI-powered legal/commercial contract understanding, risk detection, semantic comparison, and compliance platform.
- **Core Problem Solved**: Individuals and small teams sign complex agreements (employment, lease, NDA, freelance, SaaS, vendor, loan) without legal expertise. Generic chatbots summarize unreliably without systematic retrieval, deterministic risk scoring, version diffing, or citation verification.
- **Product Boundary**: Informational AI-assisted analysis only—never presented as binding legal advice; explicitly communicates uncertainty when evidence is insufficient; never auto-modifies or signs binding contracts without explicit user approval.

---

## 2. Technology Stack & Infrastructure
- **Backend**: Java 17, Spring Boot 3.4.5, Spring AI (provider-agnostic `ChatModel` & `EmbeddingModel`), Spring Security (stateless JWT + method-level `@PreAuthorize`), Spring Data JPA, Flyway.
- **Frontend**: Next.js 15.2.4 (App Router), React, TypeScript, Tailwind CSS (`15` built routes).
- **Databases & Storage**:
  - **PostgreSQL 16** (port `55432` in Docker): Relational data, Flyway migrations `V1`–`V6`, audit logs, agent execution traces.
  - **Qdrant** (port `6333`): 768-dimensional dense vector store (`cosine` similarity) with payload metadata filtering (`userId`, `documentId`, `chunkLevel`). In-memory fallback for tests.
  - **Apache Lucene**: Sparse BM25 full-text index (`./data/lucene-index`, in-memory for tests).
  - **Redis** (port `6379`): Token-bucket rate limiting, 30s negative caching, daily AI token quotas, durable ingestion queue (`ci:ingest:queue`) + dead-letter queue (`ci:ingest:dlq`). Graceful in-memory fallback when Redis is unavailable.
  - **MinIO (S3-compatible)** (ports `9010`/`9011`): Binary PDF/DOCX object storage (`contracts-bucket`), with local-disk fallback.
- **Observability**: Micrometer + Prometheus (`/actuator/prometheus` locked to `ADMIN`), SLF4J MDC `X-Request-Id` correlation filter, and the Admin-only `/admin` UI.
- **AI Providers (Zero-Code Switching via `AiProviderConfig`)**:
  - Default local dev: **Ollama** (`llama3.1:8b` / `qwen2.5:7b` for chat, `nomic-embed-text` 768d for embeddings).
  - Production cloud: **OpenAI**, **OpenAI-compatible (Gemini)**, or **Anthropic** configured purely via `application.yml` / environment variables.

---

## 3. Complete Backend Module & Controller Map

Base package: `com.contractai`

| Package | Key Classes | Responsibility |
|---|---|---|
| `admin` | `AdminController`, `AdminService` | Admin-only observability overview, dependency health, DLQ requeue, failed doc retry, user governance, quota resets |
| `agents` | `SupervisorAgent`, `SpecialistAgent`, `AgentTaskRequest`, `AgentResult`, `PromptSafetyUtils`, `AgentOrchestrationController`, `specialists/*` (6 agents), `persistence/*` | Bounded multi-agent orchestration, PII redaction, execution & task trace persistence |
| `ai` | `AiProviderConfig`, `AiProviderProperties`, `AiStatusController` | Dynamic `ChatModel` & `EmbeddingModel` bean wiring across providers |
| `audit` | `AuditService`, `AuditLogEntity`, `AuditLogRepository` | Immutable security & operational audit trail |
| `auth` | `AuthController`, `AuthService`, `AdminBootstrapRunner`, `UserEntity`, `UserProfileEntity`, `RefreshTokenEntity` | Registration, login, `HttpOnly` refresh cookie rotation, logout, single-`ADMIN` bootstrap |
| `cache` | `ResilientCacheService` | Redis key-value & negative cache with `ConcurrentHashMap` fallback |
| `common` | `ApiResponse`, `GlobalExceptionHandler`, `BadRequestException`, `UnauthorizedException`, `ResourceNotFoundException` | Uniform JSON envelope & centralized error mapping |
| `config` | `SecurityConfig`, `AsyncConfig`, `RedisConfig`, `OpenApiConfig` | Stateless security chain, CSP/browser headers, `documentIngestionExecutor` thread pool, `@EnableScheduling` |
| `document` | `DocumentController`, `DocumentService`, `DocumentIngestionService`, `DurableIngestionQueueService`, `MetadataExtractorService`, `parsing/DocumentParserService`, `storage/FileValidationService`, `storage/ObjectStorageService` | Upload, magic-byte & PDF `/JavaScript` scan, scanned-PDF OCR guard, MinIO storage, Redis queue+DLQ, PDFBox/POI parsing |
| `features.analysis` | `AnalysisController`, `ContractAnalysisService`, `RiskFindingEntity` | Systematic contract review & deterministic risk scoring |
| `features.amendments` | `AmendmentController`, `AmendmentService`, `SuggestedAmendmentEntity` | Clause rewrite proposals & human `APPROVED`/`REJECTED` workflow |
| `features.chat` | `AssistantController`, `AssistantService`, `ConversationEntity`, `MessageEntity` | Grounded Q&A, SSE streaming, 6-turn sliding window + rolling summary |
| `features.compare` | `ContractComparisonController`, `ContractComparisonService` | Clause-level & semantic Jaccard diffing across versions/agreements |
| `features.compliance` | `ComplianceController`, `ComplianceService`, `ComplianceCheckEntity` | Jurisdiction-aware requirement-to-clause matrix |
| `features.history` | `HistoryController`, `HistoryService` | Aggregated user analyses, compliance checks, reports, and audit logs |
| `features.reports` | `ReportController`, `ReportService`, `GeneratedReportEntity` | Markdown & Apache PDFBox `.pdf` report generation & download |
| `mcp` | `McpController`, `McpClientRegistry`, `McpToolProvider`, `McpToolDefinition`, `McpToolResult`, `McpCitation`, `AgentRole`, `ToolInvocationEntity`, `servers/*` (6 MCP servers) | Real Model Context Protocol tool registry, role ACLs, and execution auditing |
| `observability` | `CorrelationIdFilter`, `AiMetricsService`, `AiQuotaService` | `X-Request-Id` + MDC tracing, Micrometer counters/timers/gauges, daily token quotas |
| `rag` | `RagIndexingService`, `HybridRetrievalService`, `ParentChildChunker`, `QdrantVectorStore`, `LuceneBm25Index`, `RerankerService`, `RagSearchController`, `eval/RagEvaluationService`, `eval/RagEvaluationController` | Parent-child chunking, Qdrant + Lucene BM25, weighted RRF, reranking, 4-mode CUAD evaluation |
| `security` | `JwtService`, `JwtAuthenticationFilter`, `CustomUserDetailsService`, `LoginAttemptService`, `SecurityUtils`, `guardrails/AiGuardrailService`, `ratelimit/TokenBucketRateLimiter`, `ratelimit/RateLimitFilter` | JWT auth, brute-force lockout, GenAI guardrails, Redis token-bucket rate limiting |

---

## 4. Complete REST API Surface (`/api/v1`)

- **Auth (`/api/v1/auth`)**: `POST /register`, `POST /login`, `POST /refresh` (reads `ci_refresh_token` `HttpOnly` cookie or JSON body), `POST /logout`, `GET /me`.
- **Documents (`/api/v1/documents`)**: `POST /` (multipart upload), `GET /` (search/filter), `GET /{id}`, `GET /{id}/status`, `POST /{id}/versions`, `POST /{id}/retry`, `GET /{id}/download` (attachment), `GET /{id}/view` (inline browser preview), `DELETE /{id}`.
- **Assistant Chat (`/api/v1/assistant`)**: `POST /chat`, `POST /chat/stream` (SSE), `GET /conversations`, `GET /conversations/{id}/messages`.
- **Analysis & Risks (`/api/v1/analysis`, `/api/v1/risks`)**: `POST /analysis/contract/{documentId}`, `GET /analysis`, `GET /analysis/{id}`, `GET /risks`.
- **Comparison (`/api/v1/contracts/compare`)**: `POST /` (baseDocumentId, targetDocumentId).
- **Compliance (`/api/v1/compliance`)**: `POST /check`, `GET /`.
- **Amendments (`/api/v1/amendments`)**: `POST /suggest`, `GET /`, `PATCH /{id}` (approve/reject/edit).
- **Reports (`/api/v1/reports`)**: `POST /`, `GET /`, `GET /{id}`, `GET /{id}/download?format=md|pdf`.
- **History & Agents & MCP**: `GET /history`, `GET /agents/executions/{id}`, `GET /mcp/tools`, `GET /system/ai-status`.
- **Admin & Observability (`ROLE_ADMIN` only)**:
  - `GET /api/v1/admin/observability/overview`
  - `POST /api/v1/admin/observability/dlq/requeue`
  - `POST /api/v1/admin/observability/documents/{versionId}/retry`
  - `GET /api/v1/admin/users`, `PATCH /api/v1/admin/users/{id}/role`, `PATCH /api/v1/admin/users/{id}/status`, `POST /api/v1/admin/users/{id}/quota/reset`
  - `POST /api/v1/rag/evaluate`, `POST /api/v1/rag/evaluate/cuad-sample`, `GET /api/v1/rag/evaluations`
  - `GET /actuator/prometheus`, `GET /actuator/metrics/**`, `GET /actuator/info` (`ROLE_ADMIN` only; `/actuator/health` is `when_authorized`).

---

## 5. Database Schema (Flyway Migrations `V1`–`V6`)
1. **`V1__init_schema.sql`**: `users`, `user_profiles`, `refresh_tokens`, `audit_logs`.
2. **`V2__document_intelligence.sql`**: `documents`, `document_versions`, `document_pages`, `document_metadata`.
3. **`V3__rag_chunks.sql`**: `document_chunks` (parent/child hierarchy, `page_number`, `clause_id`, `clause_category`), `evaluation_runs`.
4. **`V4__mcp_tool_tracing.sql`**: `tool_invocations`.
5. **`V5__agent_orchestration.sql`**: `agent_executions`, `agent_tasks`.
6. **`V6__product_features.sql`**: `conversations`, `messages`, `contract_analyses`, `risk_findings`, `compliance_checks`, `suggested_amendments`, `generated_reports`.

---

## 6. Multi-Agent Architecture & Orchestration Workflow

### Central Orchestrator: `SupervisorAgent`
1. **Intent Classification**: Classifies task (`SIMPLE_QA`, `CONTRACT_ANALYSIS`, `RISK_ASSESSMENT`, `COMPLIANCE_CHECK`, `AMENDMENT_DRAFTING`, `COMPARISON`).
2. **Plan Persistence**: Creates `AgentExecutionEntity` (`status = RUNNING`, `planJson`).
3. **Selective Delegation**:
   - `SIMPLE_QA` invokes **only** `ContractAgent` (saves latency/tokens).
   - Full reviews fan out `ContractAgent`, `PolicyAgent`, and `RegulatoryAgent` in parallel, then run `RiskAgent`, `ComplianceAgent`, and `DraftingAgent` sequentially.
4. **Bounded Execution (`ExecutionBounds`)**:
   - Caps `maxSteps`, `maxToolCalls`, `maxRetries`, `maxDurationMs`, `maxContextChars`, and detects **no-progress** loops.
   - If a specialist returns `evidenceSufficient = false`, retries up to `maxRetries` before disclosing the evidence gap.
5. **Synthesis & Safety**:
   - Redacts PII (`PromptSafetyUtils.redactPii`) if `llm.provider != ollama`.
   - Synthesizes a natural-language answer grounded in `List<McpCitation>` + conversation history.
   - Sanitizes output via `AiGuardrailService` to prevent prompt/secret leakage.

### The 6 Specialist Agents (`SpecialistAgent` interface)
1. **`ContractAgent`**: Extracts parties, dates, agreement type, clauses, and passages via `DocumentMcpServer` & `RagMcpServer`.
2. **`PolicyAgent`**: Retrieves user-owned `POLICY`/`TEMPLATE` docs via `RagMcpServer` & `DocumentMcpServer`; never invents policies.
3. **`RegulatoryAgent`**: Checks jurisdiction and effective dates via `RegulatoryMcpServer` & `RagMcpServer`; refuses to fabricate laws.
4. **`RiskAgent`**: Flags unfavorable/missing clauses and computes deterministic `severity (1–5) × likelihood (1–5)` scores via `RiskMcpServer`.
5. **`ComplianceAgent`**: Cross-references contract clauses vs. policy/jurisdiction into `MEETS` / `POTENTIAL_GAP` / `MISSING` / `UNCLEAR` via `ComplianceMcpServer`.
6. **`DraftingAgent`**: Proposes alternative clause wording + obligation deltas + negotiation notes (`PENDING` user approval) via `DocumentMcpServer` & `ComplianceMcpServer`.

---

## 7. Model Context Protocol (MCP) Layer
- **`McpClientRegistry`**: Auto-discovers `McpToolProvider` beans, exposes schemas at `GET /api/v1/mcp/tools`, enforces per-`AgentRole` tool allowlists, records Micrometer `ci.mcp.tool.calls` & `ci.mcp.tool.duration`, and persists every call to `tool_invocations`.
- **6 MCP Servers**: `DocumentMcpServer`, `RagMcpServer`, `RiskMcpServer`, `ComplianceMcpServer`, `RegulatoryMcpServer`, `DatabaseMcpServer`.

---

## 8. Document Ingestion, Hybrid RAG & Product Algorithms

### Ingestion Pipeline
1. **Upload & Validation (`FileValidationService`)**: Size `<= 25 MB`, magic-byte check (`%PDF-`, `PK`), SHA-256 checksum, PDF `/JavaScript` and `/Launch` active-content rejection.
2. **Post-Commit Enqueue (`DocumentService`)**: Saves `Document` (`searchable = false`) + `DocumentVersion` (`UPLOADED`), uploads binary to MinIO/S3, and enqueues `{documentId, versionId, jurisdiction, attempt: 1}` to Redis `ci:ingest:queue` inside `TransactionSynchronization.afterCommit()`.
3. **Worker & DLQ (`DurableIngestionQueueService`)**: `@Scheduled(fixedDelay = 2000)` pops up to 5 jobs via Redis `RPOP`, runs `DocumentIngestionService.processSync(...)`, retries up to 3 times on exception, and moves permanent failures to `ci:ingest:dlq` (Admin requeueable). Falls back to `@Async` (`documentIngestionExecutor`) if Redis is unavailable.
4. **Parsing (`DocumentParserService`)**: PDFBox 3 / Apache POI. Throws `BadRequestException` if `totalPages > 0` and extracted text is empty (scanned image-only PDF requiring OCR).

### Hybrid RAG & Evaluation
- **Parent-Child Chunking**: Parent `<= 1600` chars (full legal context), Child `<= 550` chars with `90`-char overlap (sharp embeddings).
- **Dual Retrieval**: Qdrant 768d cosine similarity + Apache Lucene BM25, scoped by `userId` and optional `documentId`.
- **Fusion & Rerank**: Weighted Reciprocal Rank Fusion (`0.55 / (60 + rank_dense) + 0.45 / (60 + rank_sparse)`), followed by `lexical-cross-scorer` (or Cohere Rerank) and parent-chunk expansion.
- **4-Mode Benchmarking (`RagEvaluationService`)**: Evaluates `DENSE`, `BM25`, `HYBRID_RRF`, and `HYBRID_RRF_RERANK` on **Recall@K**, **MRR**, **NDCG@K**, and **Avg Latency (ms)**.

### Key Product Algorithms
- **Rolling Chat Context (`AssistantService`)**: Keeps the last 6 turns verbatim + prepends a rolling summary of earlier turns when history > 6 messages.
- **Semantic Clause Comparison (`ContractComparisonService`)**: Matches exact `clauseId`s first, then aligns renumbered/moved clauses via token-Jaccard similarity (`>= 0.30` same category, `>= 0.45` cross-category) as `MODIFIED` instead of false `REMOVED` + `ADDED`.
- **PDF Report Export (`ReportService.exportPdf`)**: Multi-page, line-wrapped PDF generation using Apache PDFBox 3.

---

## 9. Security, Rate Limiting, Guardrails & Single-Admin RBAC
1. **Authentication**: BCrypt (`12`), brute-force lockout (`LoginAttemptService`), JWT Access Tokens + **`HttpOnly; SameSite=Strict; Path=/api/v1/auth` Refresh Cookies** with DB token rotation.
2. **Single-`ADMIN` Invariant**: `AdminBootstrapRunner` and `AdminService` enforce `countByRoleIgnoreCase("ADMIN") <= 1`, block self-demotion/self-disable, and restrict `/api/v1/admin/**`, `/api/v1/rag/evaluate/**`, and `/actuator/prometheus|metrics|info` to `ROLE_ADMIN`.
3. **Resource Isolation & Negative Caching**: All queries scope by `SecurityUtils.currentUserId()`. Missing/unauthorized IDs are negatively cached in Redis (`30s` TTL) to blunt ID enumeration.
4. **Redis Token-Bucket Rate Limiting**: `auth` (15 burst), `ai` (25 burst), `api` (120 burst), returning `429` + `Retry-After`.
5. **GenAI Guardrails**: `AiGuardrailService` blocks prompt injection, system-prompt extraction, and off-topic general LLM abuse; `AiQuotaService` enforces `200,000` tokens/user/day; `PromptSafetyUtils.redactPii` masks SSNs and card numbers before cloud LLM calls.
6. **HTTP Security Headers**: `CSP: default-src 'self'`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `Permissions-Policy`.

---

## 10. Concurrency, Consistency, Idempotency & Scaling to 1M Users
- **Concurrency**: Stateless JWT threads, `CorrelationIdFilter` MDC cleanup in `finally`, bounded `documentIngestionExecutor` (2–6 threads, queue 50), atomic Redis `RPOP`, `ConcurrentHashMap` fallbacks.
- **Data Consistency**: `TransactionSynchronization.afterCommit()` prevents workers reading uncommitted rows; `searchable` stays `false` until all stores succeed; N+1 queries eliminated via batch-fetch + `Map` joins in `DocumentService` and `AdminService`.
- **Idempotency**: SHA-256 duplicate version detection, idempotent page/chunk replacement on ingestion retry, idempotent `AdminBootstrapRunner`, DLQ requeue resets `attempt = 1`.
- **Scaling to 1 Million Users** (100k DAU, 500–1k peak API RPS, 30–50 AI RPS, 5 TB S3, 250M vectors):
  1. K8s HPA stateless API pods + Edge CDN for Next.js.
  2. PgBouncer + PostgreSQL Read Replicas + monthly range partitioning on `audit_logs`, `messages`, `tool_invocations`, `agent_tasks`.
  3. Sharded Qdrant cluster (`user_id` tenant key + int8 scalar quantization) + OpenSearch cluster replacing local Lucene.
  4. Kafka / Redis Streams (`XREADGROUP` + `XACK`) ingestion workers + dedicated OCR service for scanned PDFs.
  5. Atomic Redis Lua token-bucket scripts, semantic LLM response caching in Redis, and tiered model routing.

---

## 11. Frontend Pages (Next.js 15 App Router)
- `/login`, `/register` (auth with `credentials: "include"` for `HttpOnly` refresh cookies)
- `/` (Dashboard: AI provider status, document count, quick actions)
- `/documents` (Upload, version management, status polling, retry, delete)
- `/analysis` (Systematic contract review + suggested amendments approval)
- `/chat` (3-column responsive Q&A, SSE streaming, clickable citations, highlighted page modal, inline file viewer, agent trace drawer)
- `/compare` (Side-by-side semantic clause diff)
- `/compliance` (Jurisdiction-aware compliance matrix)
- `/risks` (Risk findings + `.md` and `.pdf` report generation & download)
- `/history`, `/settings`
- `/admin` (**`ADMIN`-only**: Health & Telemetry, Queue/DLQ requeue, Users & AI Quotas, Agent Traces & Audit, CUAD RAG Benchmarks)

---

## 12. Automated Verification Coverage
- `AdminObservabilitySecurityTest`: Verifies `403` for `USER` on `/api/v1/admin/**`, `/actuator/prometheus`, `/rag/evaluate/**`; `200` for `ADMIN`; `X-Request-Id` propagation; self-demotion/disable prevention; **single-`ADMIN` invariant**.
- `EnhancementsIntegrationTest`: Verifies `HttpOnly` refresh cookie flow without JSON body, PII redaction, daily token quota enforcement, `/JavaScript` PDF rejection, scanned-PDF OCR error, `.pdf` report download (`%PDF-`), and CUAD benchmark endpoint.
- `SecurityAttackAndAbuseTest`: Verifies off-topic blocking, system-prompt leak blocking, CSP/browser headers, and token-bucket `429` rate limiting.
- `AuthIntegrationTest`, `DocumentIntegrationTest`, `AiProviderConfigTest`, `DocumentParserServiceTest`: Core auth, document lifecycle, AI provider bean wiring, and PDF/DOCX parsing.
