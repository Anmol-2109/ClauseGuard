<div align="center">

# ClauseGuard

**Multi-Agent Contract Intelligence, Risk Detection & Compliance Platform**

[![Java 17](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4.5-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring AI](https://img.shields.io/badge/Spring%20AI-Multi--Agent%20%26%20MCP-007396?style=flat-square)](https://spring.io/projects/spring-ai)
[![PostgreSQL 16](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-Queue%20%26%20Rate%20Limit-DC382D?style=flat-square&logo=redis&logoColor=white)](https://redis.io/)
[![Qdrant + Lucene](https://img.shields.io/badge/Hybrid%20RAG-Qdrant%20%2B%20Lucene%20BM25-6B46C1?style=flat-square)](https://qdrant.tech/)

[Architecture](#system-architecture) · [Workflows](#architecture-patterns--workflows) · [Capabilities](#platform-capabilities) · [Agents & MCP](#multi-agent-system--mcp) · [Security](#security--genai-guardrails) · [API Docs](#api-documentation-swagger--openapi-3) · [Quick Start](#quick-start)

</div>

---

> [!NOTE]
> **Informational Analysis Only**: ClauseGuard provides AI-assisted contract understanding, risk insights, and compliance matrices. It is **not** a substitute for qualified legal counsel, discloses uncertainty when evidence is insufficient, and never auto-modifies or executes binding agreements without explicit user approval.

---

## Overview

**ClauseGuard** is a production-oriented contract intelligence platform built to help individuals and teams analyze, compare, and review legal and commercial agreements with **verifiable page/clause citations**, **deterministic risk scoring**, and **strict tenant/security isolation**.

Unlike basic PDF chatbots, ClauseGuard separates reasoning, tool execution, retrieval, and scoring into distinct architectural layers:
- **Bounded Multi-Agent Orchestration**: A central `SupervisorAgent` coordinates 6 specialized agents (`ContractAgent`, `PolicyAgent`, `RegulatoryAgent`, `RiskAgent`, `ComplianceAgent`, `DraftingAgent`) with hard step, tool-call, retry, and timeout bounds.
- **Real Model Context Protocol (MCP)**: 6 reusable MCP tool servers behind `McpClientRegistry` with role-based tool ACLs and persistent execution auditing.
- **Hybrid RAG + Reranking**: Hierarchical parent-child chunking indexed in **Qdrant** (768d dense vectors) and **Apache Lucene** (sparse BM25), fused via weighted **Reciprocal Rank Fusion (RRF)** and re-ranked before synthesis.
- **Deterministic Risk & Semantic Diff**: Configurable `Severity (1–5) × Likelihood (1–5)` scoring rules and token-Jaccard semantic clause alignment across renumbered versions.
- **Production Security & Observability**: `HttpOnly` refresh cookies, single-`ADMIN` RBAC, Redis token-bucket rate limiting, GenAI prompt/PII guardrails, durable Redis ingestion queue + DLQ, Micrometer/Prometheus telemetry, and an Admin-only Observability Console.

---

## Platform Capabilities

### User Workspace
| Module | Implemented Functionality | Route |
|---|---|---|
| **Document Management** | PDF/DOCX upload (`<= 25 MB`), multi-version tracking, magic-byte & `/JavaScript` active-content scan, scanned-PDF OCR diagnostic, SHA-256 deduplication, async status tracking, retry, inline view, & delete | `/documents` |
| **Conversational Q&A** | SSE streaming (`POST /api/v1/assistant/chat/stream`) with REST fallback, 6-turn sliding window + rolling summary, clickable citation pills, highlighted page modal, inline file viewer, & Agent Trace inspector | `/chat` |
| **Contract Analysis** | Systematic extraction of parties, dates, governing law, key obligations, favorable vs. unfavorable clauses, missing protections, & suggested negotiation questions | `/analysis` |
| **Risk Detection & Reports** | Deterministic risk scoring across 9 legal/commercial dimensions + downloadable **Markdown (`.md`)** and **PDF (`.pdf`)** reports via Apache PDFBox | `/risks` |
| **Semantic Comparison** | Side-by-side comparison across versions or agreements; aligns moved/renumbered clauses as `MODIFIED` instead of false `REMOVED` + `ADDED` | `/compare` |
| **Compliance Checking** | Jurisdiction-aware requirement evaluation outputting a structured matrix (`MEETS`, `POTENTIAL_GAP`, `MISSING`, `UNCLEAR`, `INSUFFICIENT_EVIDENCE`) | `/compliance` |
| **Suggested Amendments** | Original vs. proposed clause wording with obligation deltas, assumptions, and explicit `APPROVED` / `REJECTED` human review | `/analysis` |

### Admin-Only Observability & Governance (`ROLE_ADMIN`)
| Module | Implemented Functionality | Route |
|---|---|---|
| **Health & Telemetry** | Live dependency health (PostgreSQL, Redis, Qdrant, Storage, LLM/Embeddings), Micrometer rollups (agent executions, avg latency, MCP calls/errors, estimated tokens & USD cost, HTTP 4xx/5xx errors) | `/admin` |
| **Queue & DLQ Operations** | Monitor `ci:ingest:queue` & `ci:ingest:dlq` depths, one-click DLQ requeue, and retry failed document versions | `/admin` |
| **User & Quota Governance** | Single-`ADMIN` invariant enforcement, user account enable/disable, daily AI token usage tracking, & quota resets | `/admin` |
| **Traces, Audit & Benchmarks** | Platform-wide `AgentExecution` & `AuditLog` feeds + 4-mode CUAD RAG benchmarking (`DENSE`, `BM25`, `HYBRID_RRF`, `HYBRID_RRF_RERANK`) | `/admin` |

---

## System Architecture

```mermaid
flowchart TB
    subgraph Client["Client Layer"]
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
        Spec["Contract · Policy · Regulatory · Risk · Compliance · Drafting"]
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

---

## Architecture Patterns & Workflows

### 1. Multi-Agent Orchestration Flow
`SupervisorAgent` classifies intent (`SIMPLE_QA` vs. full multi-agent review), persists an `AgentExecutionEntity` plan, selectively activates only required specialists, runs independent agents in parallel, verifies `evidenceSufficient` with bounded retries, redacts PII before cloud LLM calls, and synthesizes a cited response.

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant API as Controller + Guardrails
    participant Sup as SupervisorAgent
    participant CA as ContractAgent
    participant RegA as RegulatoryAgent
    participant RiskA as RiskAgent
    participant CompA as ComplianceAgent
    participant DraftA as DraftingAgent
    participant MCP as McpClientRegistry

    User->>API: Query / Review Request
    API->>Sup: Guardrail & Quota Passed
    alt Simple Q&A
        Sup->>CA: Retrieve & extract relevant clauses
        CA->>MCP: rag.hybrid_search + doc.get_pages
        MCP-->>CA: Ranked Passages + Citations
        CA-->>Sup: AgentResult (evidenceSufficient)
    else Full Analysis / Compliance / Drafting
        par Parallel Evidence Gathering
            Sup->>CA: Extract clauses & metadata
            Sup->>RegA: Resolve jurisdiction & effective dates
        end
        Sup->>RiskA: Deterministic 1-5 x 1-5 risk scoring
        Sup->>CompA: Cross-check clauses vs. requirements
        Sup->>DraftA: Propose advisory amendments
    end
    Sup-->>API: Grounded Answer + Citations + Execution Trace ID
```

### 2. Asynchronous Document Ingestion & DLQ Pattern
`DocumentService` commits the database transaction first (`TransactionSynchronization.afterCommit`) before pushing to Redis `ci:ingest:queue`, guaranteeing workers never read uncommitted rows. Failed jobs retry up to 3 times before moving to `ci:ingest:dlq`.

```mermaid
flowchart LR
    U["Upload (PDF/DOCX)"] --> V["FileValidationService<br/>(Magic Bytes, /JavaScript Scan, SHA-256)"]
    V --> S3["MinIO / S3"]
    V --> DB["PostgreSQL (UPLOADED, searchable=false)"]
    DB -->|afterCommit| Q["Redis Queue: ci:ingest:queue"]
    Q -->|"@Scheduled Worker"| P["DocumentParserService (PDFBox/POI + OCR Guard)"]
    P --> C["Parent-Child Chunker (1600 / 550 chars)"]
    C --> VEC["Qdrant (768d) + Lucene (BM25)"]
    VEC --> DONE["COMPLETED & searchable=true"]
    P -.->|"Retry x3 -> Exhausted"| DLQ["Redis DLQ: ci:ingest:dlq"]
```

### 3. Hybrid RAG + Reciprocal Rank Fusion (RRF)
```mermaid
flowchart LR
    Q["Query (Scoped by userId + documentId)"] --> D["Dense Search (Qdrant Cosine 768d)"]
    Q --> S["Sparse Search (Lucene BM25)"]
    D --> RRF["Weighted RRF: 0.55/(60+r_d) + 0.45/(60+r_s)"]
    S --> RRF
    RRF --> RR["Reranker (Lexical Cross-Scorer / Cohere)"]
    RR --> PE["Parent Chunk Expansion (<= 1600 chars)"]
```

> Detailed component diagrams, specialist tool ACLs, and 1-million-user scaling blueprints are documented in **[architecture/ARCHITECTURE_AND_WORKFLOW.md](architecture/ARCHITECTURE_AND_WORKFLOW.md)**.

---

## Multi-Agent System & MCP

| Component | Role & Behavior |
|---|---|
| **`SupervisorAgent`** | Intent classification, selective delegation, `ExecutionBounds` (max steps, tool calls, retries, duration, no-progress detection), PII redaction, output sanitization |
| **`ContractAgent`** | Extracts parties, dates, governing law, clauses, and supporting passages (`DocumentMcpServer`, `RagMcpServer`) |
| **`PolicyAgent`** | Retrieves user-owned `POLICY` / `TEMPLATE` documents (`RagMcpServer`, `DocumentMcpServer`) |
| **`RegulatoryAgent`** | Resolves jurisdiction and effective dates; refuses to fabricate laws (`RegulatoryMcpServer`, `RagMcpServer`) |
| **`RiskAgent`** | Identifies unfavorable/missing clauses; computes deterministic `1–5 × 1–5` risk scores (`RiskMcpServer`, `RagMcpServer`) |
| **`ComplianceAgent`** | Builds cross-document requirement matrices (`ComplianceMcpServer`, `RagMcpServer`) |
| **`DraftingAgent`** | Generates advisory clause rewrites and negotiation notes (`DocumentMcpServer`, `ComplianceMcpServer`) |
| **`McpClientRegistry`** | Tool schema discovery (`GET /api/v1/mcp/tools`), `AgentRole` allowlist enforcement, Micrometer metrics, and `tool_invocations` audit persistence |

---

## Security & GenAI Guardrails

- **Authentication**: BCrypt (`strength = 12`), brute-force lockout (`LoginAttemptService`), short-lived JWT Access Tokens, and **`HttpOnly; SameSite=Strict; Path=/api/v1/auth` Refresh Cookies** with DB rotation.
- **Single-`ADMIN` RBAC**: Only one `ADMIN` account is permitted in the database (`AdminBootstrapRunner`, `AdminService`, `UserRepository.countByRoleIgnoreCase("ADMIN")`). `/api/v1/admin/**`, `/api/v1/rag/evaluate/**`, and `/actuator/prometheus|metrics|info` require `ROLE_ADMIN`.
- **Resource Isolation & Negative Caching**: Every query scopes by `SecurityUtils.currentUserId()`. Missing/unauthorized IDs are negatively cached (`30s` TTL) in Redis.
- **Rate Limiting**: Redis Token-Bucket (`TokenBucketRateLimiter` + `RateLimitFilter`) across `auth` (15 burst), `ai` (25 burst), and `api` (120 burst) returning `429` + `Retry-After`.
- **GenAI Guardrails**: `AiGuardrailService` blocks prompt injection, system-prompt extraction, and off-topic general LLM abuse; `AiQuotaService` enforces daily per-user token limits (`200,000`/day); `PromptSafetyUtils.redactPii` masks SSNs and card numbers before cloud LLM calls.
- **Upload & Browser Hardening**: Magic-byte validation, PDF `/JavaScript` & `/Launch` rejection, scanned-PDF OCR detection, CSP (`default-src 'self'`), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`.

---

## Technology Stack & Database Schema

- **Backend**: Java 17, Spring Boot 3.4.5, Spring AI, Spring Security, Spring Data JPA, Flyway, Apache PDFBox 3, Apache POI, Apache Lucene.
- **Frontend**: Next.js 15, React, TypeScript, Tailwind CSS.
- **Infrastructure**: PostgreSQL 16, Redis, Qdrant, MinIO (S3), Prometheus, Grafana.
- **AI Providers**: Local Ollama (`llama3.1:8b` / `qwen2.5:7b` + `nomic-embed-text`), OpenAI, Gemini (OpenAI-compatible), or Anthropic via YAML/env config.

<details>
<summary><strong>Flyway Database Migrations (V1–V6)</strong></summary>

| Migration | Tables |
|---|---|
| `V1__init_schema.sql` | `users`, `user_profiles`, `refresh_tokens`, `audit_logs` |
| `V2__document_intelligence.sql` | `documents`, `document_versions`, `document_pages`, `document_metadata` |
| `V3__rag_chunks.sql` | `document_chunks`, `evaluation_runs` |
| `V4__mcp_tool_tracing.sql` | `tool_invocations` |
| `V5__agent_orchestration.sql` | `agent_executions`, `agent_tasks` |
| `V6__product_features.sql` | `conversations`, `messages`, `contract_analyses`, `risk_findings`, `compliance_checks`, `suggested_amendments`, `generated_reports` |

</details>

---

## Quick Start

### 1. Start Infrastructure
```bash
docker compose up -d
```
Starts PostgreSQL (`55432`), Redis (`6379`), Qdrant (`6333`), MinIO (`9010`/`9011`), Prometheus, and Grafana.

### 2. Start Backend
```bash
mvn -f backend/pom.xml spring-boot:run
```
> Default bootstrapped admin (override via `ADMIN_EMAIL` / `ADMIN_PASSWORD`): `admin@contractai.local` / `AdminPass!123`.

### 3. Start Frontend
```bash
cd frontend
npm install
npm run dev
```

### 4. Run Automated Verification
```bash
# Backend security, RBAC, email verification, and integration tests
mvn -f backend/pom.xml test -o -Dtest="AuthVerificationAndResetTest,AdminObservabilitySecurityTest,EnhancementsIntegrationTest,SecurityAttackAndAbuseTest,AuthIntegrationTest,DocumentIntegrationTest,AiProviderConfigTest,DocumentParserServiceTest"

# Frontend production build + TypeScript/ESLint checks
cd frontend && npm run build
```

---

## API Documentation (Swagger / OpenAPI 3)

ClauseGuard exposes interactive OpenAPI 3 documentation via **Springdoc OpenAPI** (`OpenApiConfig`):

- **Interactive Swagger UI**: [`http://localhost:8080/swagger-ui.html`](http://localhost:8080/swagger-ui.html)
- **OpenAPI 3 JSON Spec**: [`http://localhost:8080/v3/api-docs`](http://localhost:8080/v3/api-docs)

### How to Test Authenticated Endpoints in Swagger UI
1. Start the backend (`mvn -f backend/pom.xml spring-boot:run`) and open `/swagger-ui.html`.
2. Expand **`Authentication`** → **`POST /api/v1/auth/register`** (followed by **`POST /api/v1/auth/verify-email`**) or **`POST /api/v1/auth/login`** and execute it.
3. Copy `data.accessToken` from the response.
4. Click the **`Authorize`** button at the top right of Swagger UI, paste the JWT into **`bearerAuth`**, and click **Authorize**. All subsequent requests in Swagger UI will automatically send `Authorization: Bearer <token>`.

### Global Response Envelope (`ApiResponse<T>`)
Every REST endpoint returns a standardized JSON wrapper handled centrally by `ApiResponse<T>` and `GlobalExceptionHandler`:
```json
{
  "success": true,
  "data": { ... },
  "message": "Operation summary",
  "error": null,
  "timestamp": "2027-01-01T10:00:00Z"
}
```

### API Endpoint Groups
| Tag / Base Path | Access | Key Operations |
|---|---|---|
| `/api/v1/auth` | Public / Auth | `register`, `verify-email`, `resend-verification`, `login`, `refresh` (`HttpOnly` cookie), `logout`, `forgot-password`, `reset-password`, `me` |
| `/api/v1/documents` | `USER`, `ADMIN` | Multipart upload, search/filter, status polling, versioning, retry, inline `/view`, `/download`, `DELETE` |
| `/api/v1/assistant` | `USER`, `ADMIN` | Grounded `/chat`, SSE `/chat/stream`, conversation & message history |
| `/api/v1/analysis`, `/api/v1/risks` | `USER`, `ADMIN` | Trigger contract review, list analyses, inspect deterministic risk findings |
| `/api/v1/contracts/compare` | `USER`, `ADMIN` | Semantic clause-level comparison across two documents or versions |
| `/api/v1/compliance` | `USER`, `ADMIN` | Jurisdiction-aware requirement-to-clause compliance matrix |
| `/api/v1/amendments` | `USER`, `ADMIN` | Suggest clause rewrites and approve/reject proposals |
| `/api/v1/reports` | `USER`, `ADMIN` | Generate and download reports (`?format=md` or `?format=pdf`) |
| `/api/v1/mcp/tools`, `/api/v1/agents` | `USER`, `ADMIN` | Discover registered MCP tools and inspect agent execution traces |
| `/api/v1/admin/**`, `/api/v1/rag/evaluate/**` | **`ADMIN` Only** | Observability overview, dependency health, DLQ requeue, user/quota governance, 4-mode CUAD RAG benchmarks |

---

## Project Structure

```text
ClauseGuard/
├── architecture/
│   └── ARCHITECTURE_AND_WORKFLOW.md   # Full Mermaid diagrams, agent ACLs & 1M-user scaling blueprint
├── backend/
│   ├── src/main/java/com/contractai/
│   │   ├── admin/                     # Admin observability & user/quota governance APIs
│   │   ├── agents/                    # SupervisorAgent + 6 SpecialistAgents + execution tracing
│   │   ├── ai/                        # Provider-agnostic Spring AI configuration
│   │   ├── auth/                      # JWT + HttpOnly refresh cookies + single-ADMIN bootstrap
│   │   ├── document/                  # Validation, MinIO storage, Redis queue+DLQ, PDF/DOCX parsing
│   │   ├── features/                  # Chat, Analysis, Risks, Compare, Compliance, Amendments, Reports
│   │   ├── mcp/                       # McpClientRegistry + 6 MCP servers + invocation auditing
│   │   ├── observability/             # CorrelationIdFilter (MDC), Micrometer metrics, AI quotas
│   │   ├── rag/                       # Parent-child chunking, Qdrant+Lucene RRF, reranker, evaluation
│   │   └── security/                  # JWT filter, token-bucket rate limiter, GenAI guardrails
│   └── src/main/resources/db/migration/
├── frontend/                          # Next.js 15 App Router workspace & /admin console
├── docker-compose.yml                 # PostgreSQL, Redis, Qdrant, MinIO, Prometheus, Grafana
└── .gitignore                         # Excludes secrets, .env, local data, build artifacts & private docs/
```
