<div align="center">

# Contract Intelligence & Compliance Assistant

**An Evidence-First, Multi-Agent AI Platform for Contract Understanding, Deterministic Risk Detection, Semantic Version Comparison, and Jurisdiction-Aware Compliance.**

[![Java 17](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring AI](https://img.shields.io/badge/Spring%20AI-Multi--Agent%20%26%20MCP-007396?style=flat-square)](https://spring.io/projects/spring-ai)
[![Next.js 15](https://img.shields.io/badge/Next.js-15.2.4-000000?style=flat-square&logo=nextdotjs&logoColor=white)](https://nextjs.org/)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-Queue%20%26%20Rate%20Limit-DC382D?style=flat-square&logo=redis&logoColor=white)](https://redis.io/)
[![Qdrant + Lucene](https://img.shields.io/badge/Hybrid%20RAG-Qdrant%20%2B%20Lucene%20BM25-6B46C1?style=flat-square)](https://qdrant.tech/)

[Architecture](#3-system-architecture--technology-choices) · [Multi-Agent System](#4-multi-agent-system-detailed-agent-by-agent-breakdown) · [MCP Layer](#5-model-context-protocol-mcp-implementation) · [Ingestion & DLQ](#6-document-ingestion-validation--durable-queue--dlq) · [Hybrid RAG](#7-hybrid-rag-reranking--4-mode-benchmarking) · [Security](#9-security-genai-guardrails-rate-limiting--single-admin-rbac) · [Scaling to 1M](#12-concurrency-data-consistency-idempotency--scaling-to-1m-users) · [Quick Start](#13-local-setup-environment-variables--running-tests)

</div>

---

> [!NOTE]
> **Informational Analysis Only**: This platform is an AI-assisted contract understanding and risk-information system. It is **not** a substitute for qualified legal counsel, explicitly communicates uncertainty when evidence is insufficient, and never auto-modifies or executes binding agreements without explicit user approval.

---

## Table of Contents
1. [Why This Project Exists (Problem & Product Vision)](#1-why-this-project-exists-problem--product-vision)
2. [Complete Feature Matrix (What We Built)](#2-complete-feature-matrix-what-we-built)
3. [System Architecture & Technology Choices](#3-system-architecture--technology-choices)
4. [Multi-Agent System: Detailed Agent-by-Agent Breakdown](#4-multi-agent-system-detailed-agent-by-agent-breakdown)
5. [Model Context Protocol (MCP) Implementation](#5-model-context-protocol-mcp-implementation)
6. [Document Ingestion, Validation & Durable Queue + DLQ](#6-document-ingestion-validation--durable-queue--dlq)
7. [Hybrid RAG, Reranking & 4-Mode Benchmarking](#7-hybrid-rag-reranking--4-mode-benchmarking)
8. [Deterministic Risk Scoring, Semantic Diff & Compliance](#8-deterministic-risk-scoring-semantic-diff--compliance)
9. [Security, GenAI Guardrails, Rate Limiting & Single-Admin RBAC](#9-security-genai-guardrails-rate-limiting--single-admin-rbac)
10. [Production Observability & Admin Console](#10-production-observability--admin-console)
11. [Database Schema & Flyway Migrations (V1–V6)](#11-database-schema--flyway-migrations-v1v6)
12. [Concurrency, Data Consistency, Idempotency & Scaling to 1M Users](#12-concurrency-data-consistency-idempotency--scaling-to-1m-users)
13. [Local Setup, Environment Variables & Running Tests](#13-local-setup-environment-variables--running-tests)
14. [Documentation Index](#14-documentation-index)

---

## 1. Why This Project Exists (Problem & Product Vision)

Individuals, freelancers, tenants, and small businesses regularly encounter employment agreements, NDAs, SaaS subscriptions, leases, and vendor contracts without legal training. Existing tools leave a wide gap:
- **Static Document Viewers** only render pages of legalese without surfacing obligations, missing protections, or hidden liabilities.
- **Generic AI Chatbots** summarize unsystematically, hallucinate missing clauses, lack deterministic risk scoring, cannot align renumbered clauses across versions, and fail to enforce strict tenant isolation or verifiable page/clause citations.

**Contract Intelligence & Compliance Assistant** solves this with an **evidence-first, bounded multi-agent architecture** where every claim is anchored to an exact page/clause citation, every risk score is computed by deterministic business rules, and every user's documents are isolated behind strict security and GenAI guardrails.

---

## 2. Complete Feature Matrix (What We Built)

### User Workspace
| Capability | Backend & AI Implementation | Frontend Route |
|---|---|---|
| **Document Upload & Versioning** | PDF/DOCX validation (25 MB cap, magic bytes, PDF `/JavaScript` & `/Launch` scan, scanned-PDF OCR diagnostic), SHA-256 checksum, MinIO/S3 storage, async Redis queue + DLQ, automatic metadata extraction (type, parties, dates, jurisdiction, clause categories) | `/documents` |
| **Conversational Contract Q&A** | SSE streaming (`POST /api/v1/assistant/chat/stream`) with REST fallback, **6-turn sliding window + rolling summary** of earlier turns (`AssistantService`), grounded citations, highlighted page modal, inline file preview (`GET /documents/{id}/view`), and Agent Trace inspector | `/chat` |
| **Systematic Contract Analysis** | Multi-agent review extracting executive summary, key obligations, important dates, favorable vs. unfavorable clauses, missing/unclear protections, risk findings, and suggested negotiation questions | `/analysis` |
| **Deterministic Risk Detection & Reports** | Risk categorization across 9 dimensions (Financial, Liability, Termination, Confidentiality, IP, Data Protection, Operational, Dispute Resolution, Ambiguity) + downloadable **Markdown (`.md`)** and **PDF (`.pdf`)** reports via Apache PDFBox | `/risks` |
| **Semantic Contract Comparison** | Compares any two documents or versions; aligns moved/renumbered clauses via token-Jaccard similarity as `MODIFIED` instead of false `REMOVED` + `ADDED` | `/compare` |
| **Jurisdiction-Aware Compliance** | Evaluates a contract against user-supplied requirements, policies, or templates and outputs a structured compliance matrix (`MEETS`, `POTENTIAL_GAP`, `MISSING`, `UNCLEAR`, `INSUFFICIENT_EVIDENCE`) | `/compliance` |
| **Human-in-the-Loop Amendments** | Generates original vs. proposed clause wording, explains obligation deltas and assumptions, and enforces explicit `APPROVED` / `REJECTED` review by the user | `/analysis` |

### Admin-Only Console (`ROLE_ADMIN`)
| Capability | Backend & Security Implementation | Frontend Route |
|---|---|---|
| **Single-`ADMIN` Governance** | Enforced at bootstrap (`AdminBootstrapRunner`) and API (`UserRepository.countByRoleIgnoreCase("ADMIN") <= 1`); self-demotion/self-disable blocked | `/admin` |
| **Observability Overview** | Real-time dependency health (PostgreSQL, Redis, Qdrant, Storage, LLM/Embeddings), Micrometer telemetry (agent executions, avg latency, MCP calls/failures, estimated AI tokens & USD cost, HTTP 4xx/5xx errors), `X-Request-Id` MDC correlation | `/admin` |
| **Queue & DLQ Recovery** | Inspect `ci:ingest:queue` and `ci:ingest:dlq` depths, requeue dead-letter jobs, and retry failed document versions | `/admin` |
| **User & Quota Governance** | List users, inspect daily AI token usage, reset daily quotas, toggle account enabled status, and manage roles | `/admin` |
| **Audit, Agent Traces & Benchmarks** | Inspect platform-wide `AgentExecution` & `AuditLog` feeds, and trigger 4-mode CUAD-style RAG benchmarks (`DENSE`, `BM25`, `HYBRID_RRF`, `HYBRID_RRF_RERANK`) | `/admin` |

---

## 3. System Architecture & Technology Choices

```mermaid
flowchart TB
    subgraph Client["Frontend (Next.js 15 + React + TypeScript + Tailwind)"]
        UI["User Workspace (/documents, /chat, /analysis, /compare, /compliance, /risks)"]
        AdminUI["Admin Console (/admin — ROLE_ADMIN Only)"]
    end

    subgraph Edge["Security, Rate-Limiting & Correlation Edge"]
        Corr["CorrelationIdFilter (X-Request-Id + SLF4J MDC)"]
        Auth["JwtAuthenticationFilter + HttpOnly Refresh Cookie"]
        RL["TokenBucketRateLimiter (Redis: Auth 15 / AI 25 / API 120)"]
        Guard["AiGuardrailService + AiQuotaService"]
    end

    subgraph Agents["Multi-Agent Orchestration (com.contractai.agents)"]
        Sup["SupervisorAgent (Planner, Bounded Loop, PII Redactor, Synthesizer)"]
        Spec["6 Specialists: Contract · Policy · Regulatory · Risk · Compliance · Drafting"]
    end

    subgraph MCP["Model Context Protocol (com.contractai.mcp)"]
        Reg["McpClientRegistry (Role ACLs + ToolInvocation Audit)"]
        Servers["Document · RAG · Risk · Compliance · Regulatory · Database MCP Servers"]
    end

    subgraph Data["Persistence, Search & AI Providers"]
        PG["PostgreSQL 16 (Flyway V1–V6)"]
        Redis["Redis (Rate Limits, Negative Cache, Quotas, Queue + DLQ)"]
        Search["Qdrant (768d Vectors) + Apache Lucene (BM25)"]
        S3["MinIO / S3 (Contract Binaries)"]
        LLM["Spring AI (Ollama / OpenAI / Gemini / Anthropic)"]
    end

    UI & AdminUI --> Corr --> Auth --> RL --> Guard --> Sup
    Sup --> Spec --> Reg --> Servers
    Servers --> PG & Search & S3
    Sup --> LLM
    RL & Guard --> Redis
```

> Full sequence diagrams and detailed workflows are in **[docs/ARCHITECTURE_AND_WORKFLOW.md](docs/ARCHITECTURE_AND_WORKFLOW.md)**.

| Layer | Technology | Why We Chose It |
|---|---|---|
| **Backend Core** | Java 17, Spring Boot 3.4.5 | Strong static typing, mature Spring Security/Data ecosystem, predictable JVM performance for enterprise backends |
| **AI & Agents** | Spring AI (`ChatModel`, `EmbeddingModel`) | Provider-agnostic abstraction: swap local Ollama (`llama3.1:8b`, `nomic-embed-text`) for OpenAI, Gemini, or Anthropic via YAML/env vars with zero code changes |
| **Relational DB** | PostgreSQL 16 + Flyway (`V1`–`V6`) | ACID guarantees for multi-tenant ownership, audit logs, agent execution traces, and deterministic versioned migrations |
| **Vector DB** | Qdrant (`768d` cosine) | Fast HNSW vector search with payload metadata filtering (`userId`, `documentId`, `chunkLevel`) and in-memory test fallback |
| **Sparse Index** | Apache Lucene (BM25) | Exact lexical matching for legal section numbers (`SECTION 4`), dollar caps, and defined entity names |
| **Cache & Queue** | Redis (`ResilientCacheService`) | Sub-millisecond token-bucket rate limiting, negative caching, daily AI token quotas, and durable ingestion queue + DLQ—with graceful in-memory fallback when Redis is absent |
| **Object Storage** | MinIO (S3-compatible) | Decouples large binary PDF/DOCX storage from PostgreSQL |
| **Frontend** | Next.js 15, React, TypeScript, Tailwind CSS | Responsive App Router UI, smooth transitions, streaming SSE chat, and type-safe API client |

---

## 4. Multi-Agent System: Detailed Agent-by-Agent Breakdown

Located in `backend/src/main/java/com/contractai/agents/`:

### `SupervisorAgent` (Central Orchestrator)
- **Role**: Classifies user intent (`SIMPLE_QA`, `CONTRACT_ANALYSIS`, `RISK_ASSESSMENT`, `COMPLIANCE_CHECK`, `AMENDMENT_DRAFTING`, `COMPARISON`), builds a persisted `AgentExecutionEntity` plan, delegates to relevant specialists, checks evidence sufficiency, manages bounded retries, redacts PII for cloud LLMs, and synthesizes the final response.
- **Selective Activation**: Does **not** blindly run all 6 agents on every prompt. Simple questions invoke only `ContractAgent`; full reviews run `ContractAgent` + `PolicyAgent` + `RegulatoryAgent` in parallel, then `RiskAgent`, `ComplianceAgent`, and `DraftingAgent` sequentially as needed.
- **Execution Bounds**: Enforces `maxSteps`, `maxToolCalls`, `maxRetries`, `maxDurationMs`, `maxContextChars`, and **no-progress detection** (terminates gracefully if consecutive steps yield zero new evidence).
- **Inter-Agent Contract**: Specialists implement `SpecialistAgent.execute(AgentTaskRequest)` and return an immutable `AgentResult` (`agentRole`, `status`, `summary`, `structuredPayload`, `List<McpCitation>`, `evidenceSufficient`, `confidence`, `errorMessage`), persisted in `agent_tasks`.

### The 6 Specialist Agents (`com.contractai.agents.specialists`)
1. **`ContractAgent`**: Extracts agreement metadata (parties, dates, governing law, type), classifies clauses, and retrieves supporting contract passages via `DocumentMcpServer` & `RagMcpServer`. Marks `evidenceSufficient = false` if no passages match.
2. **`PolicyAgent`**: Retrieves user-uploaded `POLICY` or `TEMPLATE` documents strictly filtered by `userId` and `documentType` via `RagMcpServer` & `DocumentMcpServer`. Never invents company rules.
3. **`RegulatoryAgent`**: Determines required jurisdiction and effective date via `RegulatoryMcpServer` & `RagMcpServer`, and explicitly flags missing jurisdictional data rather than fabricating statutes.
4. **`RiskAgent`**: Examines extracted clauses for unfavorable obligations, missing protections, and ambiguity, then delegates scoring to deterministic rules (`RiskMcpServer`, `RagMcpServer`).
5. **`ComplianceAgent`**: Cross-references extracted contract clauses against policy and regulatory requirements via `ComplianceMcpServer` & `RagMcpServer`, producing a structured matrix (`MEETS`, `POTENTIAL_GAP`, `MISSING`, `UNCLEAR`, `INSUFFICIENT_EVIDENCE`).
6. **`DraftingAgent`**: Proposes alternative clause wording, explains how the change alters legal obligations, documents assumptions, and attaches negotiation notes via `DocumentMcpServer` & `ComplianceMcpServer`—strictly as non-binding suggestions requiring user approval.

---

## 5. Model Context Protocol (MCP) Implementation

Located in `backend/src/main/java/com/contractai/mcp/`:
- **`McpClientRegistry`**: Auto-discovers all `McpToolProvider` beans, exposes tool schemas at `GET /api/v1/mcp/tools`, enforces **per-`AgentRole` tool allowlists**, records Micrometer `ci.mcp.tool.calls` & `ci.mcp.tool.duration` metrics, and persists every call to `tool_invocations` (`ToolInvocationEntity`).
- **6 Logical MCP Servers** (`com.contractai.mcp.servers`):
  - `DocumentMcpServer`: Document metadata, page text, clause listings, version diffs.
  - `RagMcpServer`: Hybrid RRF + reranked retrieval scoped by `userId` and `documentId`.
  - `RiskMcpServer`: Deterministic risk-scoring rule engine (`severity * likelihood`).
  - `ComplianceMcpServer`: Requirement-to-clause matrix evaluation.
  - `RegulatoryMcpServer`: Jurisdiction & effective-date verification.
  - `DatabaseMcpServer`: Read-only structured queries for persisted analyses and findings.

---

## 6. Document Ingestion, Validation & Durable Queue + DLQ

1. **Validation (`FileValidationService`)**: Enforces 25 MB max size, verifies PDF (`%PDF-`) and DOCX (`PK`) magic bytes, computes SHA-256 checksums, and scans PDF bytes for active content (`/JavaScript`, `/Launch`).
2. **Storage & Post-Commit Enqueue (`DocumentService`)**: Uploads raw bytes to MinIO/S3, saves `DocumentEntity` (`searchable = false`) and `DocumentVersionEntity` (`UPLOADED`), and registers a `TransactionSynchronization.afterCommit()` hook so ingestion never starts before the DB row is committed.
3. **Durable Queue & DLQ (`DurableIngestionQueueService`)**:
   - Pushes `{documentId, versionId, jurisdiction, attempt: 1}` to Redis list `ci:ingest:queue`.
   - `@Scheduled(fixedDelay = 2000)` worker pops up to 5 jobs per tick via `RPOP` and runs `DocumentIngestionService.processSync(...)`.
   - Retries transient failures up to **3 attempts** before moving poisoned jobs to `ci:ingest:dlq` (inspectable and requeueable by `ADMIN` at `/admin`). Falls back to `@Async` (`documentIngestionExecutor`) if Redis is unavailable.
4. **Parsing & Scanned-PDF Guard (`DocumentParserService`)**: Uses Apache PDFBox 3 and Apache POI. If `totalPages > 0` and extracted text is empty across all pages (scanned image-only PDF), throws a diagnostic `BadRequestException` indicating OCR is required.

---

## 7. Hybrid RAG, Reranking & 4-Mode Benchmarking

Located in `backend/src/main/java/com/contractai/rag/`:
1. **Hierarchical Parent-Child Chunking (`ParentChildChunker`)**:
   - **Parent chunks** (`<= 1600` chars) preserve surrounding legal context (provisos, exceptions, cross-references).
   - **Child chunks** (`<= 550` chars, `90`-char overlap) provide high-precision vector embeddings.
2. **Hybrid Retrieval (`HybridRetrievalService`)**:
   - **Dense**: 768-dim embeddings in Qdrant (`cosine` similarity) filtered by `userId` and optional `documentId`.
   - **Sparse**: Apache Lucene BM25 index for exact clause numbers, defined terms, and monetary figures.
   - **Weighted Reciprocal Rank Fusion (RRF)**: Merges rankings using `0.55 / (60 + rank_dense) + 0.45 / (60 + rank_sparse)`.
   - **Reranking & Parent Expansion**: Re-scores top candidates via `lexical-cross-scorer` (or Cohere Rerank via `RERANKER_PROVIDER=cohere`), then expands matched child chunks to their parent context.
3. **4-Mode Benchmarking (`RagEvaluationService` & `RagEvaluationController`)**:
   - `POST /api/v1/rag/evaluate/cuad-sample` (Admin-only) benchmarks `DENSE`, `BM25`, `HYBRID_RRF`, and `HYBRID_RRF_RERANK` on **Recall@K**, **MRR**, **NDCG@K**, and **Avg Latency (ms)**, persisting results to `evaluation_runs`.

---

## 8. Deterministic Risk Scoring, Semantic Diff & Compliance

- **Deterministic Risk Scoring**: The LLM extracts clause evidence and classifies risk category/severity/likelihood; deterministic rules compute `baseScore = severity (1–5) × likelihood (1–5)` and map to `LOW` (`1–5`), `MEDIUM` (`6–11`), `HIGH` (`12–19`), `CRITICAL` (`20–25`).
- **Semantic Clause Comparison (`ContractComparisonService`)**: Aligns clauses across two versions by exact `clauseId` first, then uses `findBestSemanticMatch` (token-Jaccard similarity `>= 0.30` within same category or `>= 0.45` cross-category) so renumbered/renamed clauses are accurately reported as `MODIFIED` instead of false `REMOVED` + `ADDED`.
- **PDF Report Export (`ReportService.exportPdf`)**: Converts Markdown reports into multi-page, word-wrapped PDF documents via Apache PDFBox (`GET /api/v1/reports/{id}/download?format=pdf`).

---

## 9. Security, GenAI Guardrails, Rate Limiting & Single-Admin RBAC

1. **Authentication & Session Security**: BCrypt (`strength = 12`) password hashing, account lockout after repeated failed logins (`LoginAttemptService`), short-lived JWT Access Tokens, and **`HttpOnly; SameSite=Strict; Path=/api/v1/auth` Refresh Cookies** with DB rotation (`RefreshToken` entity).
2. **Single-`ADMIN` RBAC**: Only **one `ADMIN`** can exist in the database (`AdminBootstrapRunner`, `UserRepository.countByRoleIgnoreCase("ADMIN")`, `AdminService`). `/api/v1/admin/**`, `/api/v1/rag/evaluate/**`, `/actuator/prometheus`, `/actuator/metrics/**`, and `/actuator/info` are locked to `ROLE_ADMIN` in `SecurityConfig` and via `@PreAuthorize("hasRole('ADMIN')")`. Self-demotion and self-disable are blocked.
3. **Resource-Level Ownership & Negative Caching**: All data accessors filter by `SecurityUtils.currentUserId()`. Missing/unauthorized resource IDs are negatively cached in Redis (`30s` TTL) via `ResilientCacheService` to blunt enumeration attacks.
4. **Redis Token-Bucket Rate Limiting (`TokenBucketRateLimiter`, `RateLimitFilter`)**: Per-actor buckets: `auth` (15 burst), `ai` (25 burst), `api` (120 burst), returning `429 Too Many Requests` + `Retry-After`.
5. **GenAI Guardrails (`AiGuardrailService`, `AiQuotaService`, `PromptSafetyUtils`)**:
   - Blocks prompt injection, system-prompt extraction, and off-topic general LLM abuse (e.g., `"What is Python?"`).
   - Enforces per-user daily AI token quotas (`200,000` tokens/day).
   - Masks SSNs and 13–19 digit card/account numbers (`PromptSafetyUtils.redactPii`) before cloud LLM calls.
6. **Browser Security Headers**: `Content-Security-Policy: default-src 'self'`, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy`.

---

## 10. Production Observability & Admin Console

- **`CorrelationIdFilter`**: Attaches/propagates `X-Request-Id` on every request/response, populates SLF4J `MDC` (`requestId`, `userId`), and records `ci.http.errors` counters.
- **`AiMetricsService`**: Tracks bounded-cardinality Micrometer metrics (`ci.agent.executions`, `ci.agent.execution.duration`, `ci.mcp.tool.calls`, `ci.mcp.tool.duration`, `ci.rag.retrieval.duration`, `ci.ai.tokens.estimated`, `ci.ai.cost.usd`, `ci.http.errors`, `ci.ingest.queue.depth`, `ci.ingest.dlq.depth`).
- **Admin Console (`/admin`)**: Real-time dependency health, Micrometer KPIs, Queue/DLQ requeue & failed version retry, user role/status/quota management, platform-wide `AgentExecution` & `AuditLog` feeds, and CUAD RAG benchmarks.

---

## 11. Database Schema & Flyway Migrations (`V1`–`V6`)

Located in `backend/src/main/resources/db/migration/`:

| Migration | Tables Created |
|---|---|
| `V1__init_schema.sql` | `users`, `user_profiles`, `refresh_tokens`, `audit_logs` |
| `V2__document_intelligence.sql` | `documents`, `document_versions`, `document_pages`, `document_metadata` |
| `V3__rag_chunks.sql` | `document_chunks` (parent/child hierarchy, `page_number`, `clause_id`, `clause_category`), `evaluation_runs` |
| `V4__mcp_tool_tracing.sql` | `tool_invocations` |
| `V5__agent_orchestration.sql` | `agent_executions`, `agent_tasks` |
| `V6__product_features.sql` | `conversations`, `messages`, `contract_analyses`, `risk_findings`, `compliance_checks`, `suggested_amendments`, `generated_reports` |

---

## 12. Concurrency, Data Consistency, Idempotency & Scaling to 1M Users

### 12.1 Concurrency & Thread-Safety Model
1. **Stateless HTTP Request Threads**: `SecurityConfig` sets `SessionCreationPolicy.STATELESS`. No `HttpSession` state is held on the JVM heap, allowing any request to hit any horizontal replica. `CorrelationIdFilter` stores `requestId` and `userId` in thread-local SLF4J `MDC` and always clears them in a `finally` block so pooled Tomcat threads never leak context.
2. **Bounded Async & Worker Concurrency**: `AsyncConfig` configures `documentIngestionExecutor` (`corePoolSize = 2`, `maxPoolSize = 6`, `queueCapacity = 50`, prefix `doc-ingest-`) to bound CPU/memory during PDF parsing and embedding generation. `DurableIngestionQueueService` pops up to 5 jobs per 2-second poll cycle using atomic Redis `RPOP`.
3. **Parallel Specialist Fan-Out**: Inside `SupervisorAgent`, independent specialists (`ContractAgent`, `PolicyAgent`, `RegulatoryAgent`) can run concurrently while dependent specialists (`RiskAgent`, `ComplianceAgent`, `DraftingAgent`) execute sequentially after upstream `AgentResult`s are collected.
4. **Thread-Safe In-Memory Fallbacks**: `TokenBucketRateLimiter` uses `ConcurrentHashMap<String, BucketState>` with per-bucket `synchronized` refill/consume blocks; `ResilientCacheService` uses `ConcurrentHashMap` with expiry timestamps when Redis is unavailable.

### 12.2 Data Consistency & Transactional Integrity
1. **No Phantom Queue Jobs (`TransactionSynchronization.afterCommit`)**: `DocumentService.triggerIngestionAfterCommit(...)` registers a `TransactionSynchronization` callback so `durableIngestionQueueService.enqueue(...)` fires **only after PostgreSQL commits** `DocumentEntity` and `DocumentVersionEntity`—preventing workers from reading uncommitted rows.
2. **Searchability Gate (`searchable = false` until `COMPLETED`)**: `DocumentEntity.searchable` remains `false` until PDF extraction, metadata extraction, PostgreSQL page persistence, Qdrant vector upsert, and Lucene BM25 indexing **all succeed**.
3. **Single-`ADMIN` Invariant**: `AdminBootstrapRunner` and `AdminService.updateUserRole(...)` enforce `countByRoleIgnoreCase("ADMIN") <= 1` inside `@Transactional` boundaries and reject self-demotion/self-disable.
4. **N+1 Query Elimination & Cross-Store Cleanup**: `DocumentService` and `AdminService` batch-fetch related versions, metadata, and profiles and join them in memory via `Map<UUID, ...>`. Deleting a document cleans Qdrant vectors, Lucene docs, MinIO/S3 objects, and relational rows.

### 12.3 Idempotency & Retry Safety
1. **Upload Deduplication via SHA-256 (`checksum_sha256`)**: `FileValidationService` computes the SHA-256 hash of every uploaded file; `DocumentVersionRepository.findByDocumentIdAndChecksumSha256(...)` detects duplicate uploads.
2. **Idempotent Re-Indexing on Retry**: On retry (up to 3 attempts in `DurableIngestionQueueService` before moving to `ci:ingest:dlq`), `DocumentIngestionService.processSync(...)` runs `pageRepository.deleteByDocumentVersionId(versionId)` and replaces chunks cleanly—preventing duplicate pages or vectors.
3. **Idempotent Bootstrap & DLQ Requeue**: `AdminBootstrapRunner` checks `findByEmailIgnoreCase` and `countByRoleIgnoreCase("ADMIN")` before inserting; `requeueDlq()` resets `attempt = 1`.

### 12.4 Scaling to 1 Million Users: Capacity Math & Production Blueprint

> [!IMPORTANT]
> **Capacity Target (1M Registered Users · 100k DAU · 500–1,000 Peak API RPS · 30–50 AI RPS)**: ~5 TB S3 object storage (`5M docs × 1 MB`), ~250M 768d vectors (`~750 GB` float32 RAM unquantized, or **`~190 GB RAM`** with Qdrant int8 scalar quantization).

1. **Stateless API Tier (Kubernetes HPA)**: Autoscale 20–100 Spring Boot pods behind an L7 Load Balancer; serve Next.js static/SSR via Edge CDN.
2. **Database Scaling (PostgreSQL)**: **PgBouncer** (`transaction` pooling), **Primary + Read Replicas** (`@Transactional(readOnly = true)` routed to replicas), and **monthly range partitioning** on `audit_logs`, `tool_invocations`, `agent_tasks`, and `messages`.
3. **Distributed Vector & Sparse Search**: **Qdrant Distributed Cluster** sharded by `user_id` with int8 scalar quantization (4× RAM savings, <1% recall drop) + **OpenSearch / Elasticsearch** replacing local filesystem Lucene.
4. **Decoupled Ingestion & OCR Workers**: Replace the `@Scheduled` Redis list poller with **Kafka or Redis Streams** (`XREADGROUP` + `XACK`) driving autoscaling ingestion and dedicated OCR workers (Tesseract / AWS Textract) for scanned PDFs.
5. **Distributed Rate Limiting, Caching & FinOps**: Upgrade `TokenBucketRateLimiter` to **atomic Redis Lua scripts**; add a **Semantic LLM Response Cache** in Redis keyed by `(documentVersionId, normalizedQueryEmbedding)` to cut repeat LLM calls by 30–50%; use **Tiered Model Routing** (8B/Flash for `SIMPLE_QA`, frontier models for `COMPLIANCE_CHECK` and `DRAFTING`).

---

## 13. Local Setup, Environment Variables & Running Tests

### 1. Start Infrastructure (PostgreSQL, Redis, Qdrant, MinIO, Prometheus, Grafana)
```bash
docker compose up -d
```

### 2. Start Backend (Java 17 + Spring Boot)
```bash
mvn -f backend/pom.xml spring-boot:run
```
Key environment variables (`backend/src/main/resources/application.yml`):
- `LLM_PROVIDER` (`ollama` | `openai` | `openai-compatible` | `anthropic`), `LLM_MODEL` (`llama3.1:8b`), `EMBEDDING_PROVIDER` (`ollama`), `EMBEDDING_MODEL` (`nomic-embed-text`)
- `ADMIN_EMAIL` (default `admin@contractai.local`), `ADMIN_PASSWORD` (default `AdminPass!123`)
- `JWT_SECRET`, `APP_AI_DAILY_TOKEN_QUOTA` (default `200000`)

### 3. Start Frontend (Next.js 15)
```bash
cd frontend
npm install
npm run dev
```

### 4. Run Automated Verification
```bash
# Backend integration, RBAC, and security tests (H2 + deterministic test embeddings)
mvn -f backend/pom.xml test -o -Dtest="AdminObservabilitySecurityTest,EnhancementsIntegrationTest,SecurityAttackAndAbuseTest,AuthIntegrationTest,DocumentIntegrationTest,AiProviderConfigTest,DocumentParserServiceTest"

# Frontend production build + TypeScript/ESLint check
cd frontend && npm run build
```

---

## 14. Documentation Index

| Document | Purpose |
|---|---|
| **[docs/ARCHITECTURE_AND_WORKFLOW.md](docs/ARCHITECTURE_AND_WORKFLOW.md)** | Full Mermaid diagrams for platform architecture, multi-agent orchestration, MCP ACLs, ingestion/DLQ, Hybrid RAG, and 1M-user scaling |
| **[docs/INTERVIEW_DEEP_DIVE.md](docs/INTERVIEW_DEEP_DIVE.md)** | 35+ deep-dive technical interview questions and senior-level answers across 7 topics |
| **[docs/PROJECT_MASTER_CONTEXT.md](docs/PROJECT_MASTER_CONTEXT.md)** | Single-file technical dossier formatted for uploading to Claude/LLMs to generate mock interviews and FAQs |
