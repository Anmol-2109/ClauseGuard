# System Architecture & Multi-Agent Workflow

This document details the production architecture, multi-agent communication protocol, MCP tool layer, document ingestion pipeline, hybrid RAG retrieval, and security controls of **Contract Intelligence & Compliance Assistant**.

---

## 1. High-Level Platform Architecture

```mermaid
flowchart TB
    subgraph Client["Frontend (Next.js 15 + React + Tailwind)"]
        UI["User Workspace (/documents, /chat, /analysis, /compare, /compliance, /risks)"]
        AdminUI["Admin & Observability Console (/admin — ROLE_ADMIN only)"]
    end

    subgraph Edge["Security & Observability Edge"]
        Corr["CorrelationIdFilter (X-Request-Id + SLF4J MDC)"]
        JWT["JwtAuthenticationFilter (Access JWT + HttpOnly Refresh Cookie)"]
        RL["RateLimitFilter (Redis Token-Bucket: Auth / AI / General)"]
        Guard["AiGuardrailService (Prompt Injection, System Leak, Off-Topic Block)"]
    end

    subgraph Agents["Multi-Agent Orchestration Layer"]
        Sup["SupervisorAgent (Planner, Bounded Loop, Evidence Gate, Synthesizer)"]
        CA["ContractAgent"]
        PA["PolicyAgent"]
        RA["RegulatoryAgent"]
        RiskA["RiskAgent (Deterministic 1-5 x 1-5 Scoring)"]
        CompA["ComplianceAgent (Cross-Doc Matrix)"]
        DraftA["DraftingAgent (Advisory Amendments)"]
    end

    subgraph MCP["Shared Model Context Protocol (MCP) Tool Layer"]
        Reg["McpToolRegistry (Audited ToolInvocation Persistence)"]
        DocMCP["Document MCP (Metadata, Pages, Clauses, Compare)"]
        RagMCP["RAG MCP (Hybrid RRF + Rerank Search)"]
        RiskMCP["Risk & Compliance MCP (Deterministic Rules)"]
        DraftMCP["Drafting MCP (Clause Rewrite & Templates)"]
    end

    subgraph Data["Persistence, Search & AI Providers"]
        PG["PostgreSQL 16 (Flyway V1-V6, JPA Entities, Audit Logs)"]
        Redis["Redis (Token Bucket, Negative Cache, Daily Quotas, Ingestion Queue + DLQ)"]
        Qdrant["Qdrant (768d Dense Vectors)"]
        Lucene["Apache Lucene (BM25 Sparse Index)"]
        MinIO["MinIO / S3 (Encrypted Document Binary Storage)"]
        LLM["Provider-Agnostic Spring AI (Ollama / OpenAI / Gemini / Anthropic)"]
    end

    UI --> Corr
    AdminUI --> Corr
    Corr --> JWT --> RL --> Guard --> Sup

    Sup --> CA & PA & RA & RiskA & CompA & DraftA
    CA & PA & RA & RiskA & CompA & DraftA --> Reg
    Reg --> DocMCP & RagMCP & RiskMCP & DraftMCP

    DocMCP --> PG & MinIO
    RagMCP --> Qdrant & Lucene
    Sup --> LLM
    RL & Guard --> Redis
    PG -.-> AdminUI
    Redis -.-> AdminUI
```

---

## 2. Multi-Agent Communication & Orchestration Flow

The **SupervisorAgent** never executes specialist retrieval or scoring directly. Instead, it acts as a bounded central orchestrator using an explicit state machine:

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant API as Assistant / Analysis Controller
    participant Guard as AiGuardrailService + AiQuotaService
    participant Sup as SupervisorAgent
    participant CA as ContractAgent
    participant RiskA as RiskAgent
    participant RegA as RegulatoryAgent
    participant CompA as ComplianceAgent
    participant DraftA as DraftingAgent
    participant MCP as McpToolRegistry
    participant LLM as Spring AI ChatModel

    User->>API: Request (Chat / Analysis / Compliance / Amendment)
    API->>Guard: Check Prompt Injection, Off-Topic, & Daily Token Quota
    Guard-->>API: Allowed (or 400/429 Blocked + Audit Log)
    API->>Sup: Execute with TaskType + ExecutionBounds

    Sup->>Sup: Classify Task & Build Plan (AgentExecutionEntity)
    alt Simple Q&A
        Sup->>CA: Extract & retrieve relevant contract passages
        CA->>MCP: rag.hybrid_search + doc.get_pages
        MCP-->>CA: Ranked Parent+Child Passages + Citations
        CA-->>Sup: AgentResult (evidenceSufficient=true)
    else Full Review / Compliance / Amendments
        par Parallel Evidence Gathering
            Sup->>CA: Extract clauses & metadata
            Sup->>RegA: Resolve jurisdiction & regulatory context
        end
        CA-->>Sup: Clauses + Citations
        RegA-->>Sup: Jurisdiction rules / gaps
        Sup->>RiskA: Assess unfavorable/missing clauses
        RiskA->>MCP: risk.score_deterministic (Severity 1-5 x Likelihood 1-5)
        RiskA-->>Sup: Deterministic RiskFindings
        opt Compliance Requested
            Sup->>CompA: Cross-check Contract Clauses vs Policy/Jurisdiction
            CompA-->>Sup: Compliance Matrix (Meets / Gap / Unclear)
        end
        opt Amendments Requested
            Sup->>DraftA: Propose alternative wording + negotiation notes
            DraftA-->>Sup: SuggestedAmendments (requires user approval)
        end
    end

    Sup->>Sup: Evidence Sufficiency Check (Retry <= maxRetries if gaps)
    Sup->>Sup: Redact PII (if cloud LLM) & Synthesize Natural-Language Answer
    Sup->>LLM: Grounded prompt + Conversation Sliding Window + Rolling Summary
    LLM-->>Sup: Natural-language response
    Sup->>Guard: Output Sanitization (strip any prompt/secret leakage)
    Sup-->>API: Final Answer + Verified Citations + AgentExecution Trace ID
    API-->>User: Streamed SSE / JSON Response + X-Request-Id
```

### Bounded Execution Guarantees
Every multi-agent run is persisted (`AgentExecutionEntity` + per-agent `AgentTaskEntity`) and constrained by `ExecutionBounds`:
- **Max Steps**: Caps total agent invocations per request.
- **Max Tool Calls**: Prevents runaway MCP tool loops.
- **Max Retries**: Bounded retries when an agent reports `evidenceSufficient = false`.
- **Max Duration**: Wall-clock timeout enforcement.
- **Max Context Size**: Context window budgeting + 6-turn sliding window + rolling summary of older turns.
- **No-Progress Detection**: Terminates gracefully if repeated iterations yield no new evidence.

---

## 3. Asynchronous Document Ingestion & DLQ Pipeline

```mermaid
flowchart LR
    U["Multipart Upload (PDF / DOCX)"] --> V["FileValidationService<br/>(Magic Bytes, 25MB Cap, PDF /JavaScript & /Launch Scan, SHA-256)"]
    V --> S3["MinIO / S3 Storage"]
    V --> DB1["PostgreSQL<br/>Document + Version (UPLOADED)"]
    DB1 -->|"After Commit"| Q["DurableIngestionQueueService<br/>Redis List: ci:ingest:queue"]
    Q -->|"@Scheduled Worker (2s)"| P["DocumentParserService<br/>(PDFBox / Apache POI + Scanned PDF OCR Guard)"]
    P --> M["MetadataExtractorService<br/>(Parties, Dates, Jurisdiction, Categories)"]
    M --> C["Parent-Child Chunker<br/>(Parent <= 1600 chars, Child <= 550 chars)"]
    C --> E["EmbeddingModel (768d nomic-embed-text)"]
    E --> VEC["Qdrant Vector Store"]
    C --> LUC["Apache Lucene BM25 Index"]
    VEC & LUC --> DONE["Mark Document COMPLETED & searchable=true"]

    P & E -.->|"Exception (Attempts <= 3)"| Q
    Q -.->|"Exhausted 3 Attempts"| DLQ["Dead-Letter Queue: ci:ingest:dlq<br/>(Admin Requeue via /admin)"]
```

---

## 4. Hybrid RAG + Reciprocal Rank Fusion + Reranking

```mermaid
flowchart LR
    Query["User Query + UserId + DocumentId Filter"] --> Dense["Dense Vector Search<br/>(Qdrant Cosine Similarity)"]
    Query --> Sparse["Sparse Lexical Search<br/>(Apache Lucene BM25)"]
    Dense --> RRF["Reciprocal Rank Fusion<br/>score = 0.55/(k+r_d) + 0.45/(k+r_s), k=60"]
    Sparse --> RRF
    RRF --> Rerank["Cross-Scoring Reranker<br/>(Lexical Cross-Scorer / Cohere)"]
    Rerank --> Parent["Parent Context Expansion<br/>(Resolve Parent Chunk <= 1600 chars)"]
    Parent --> Cite["Exact Citation Mapping<br/>(Document, Page, Clause ID, Snippet)"]
```

---

## 5. Single-Admin RBAC & Security Controls

| Layer | Control | Implementation |
|---|---|---|
| **Authentication** | Stateless JWT Access + `HttpOnly; SameSite=Strict` Refresh Cookie | `JwtService`, `AuthController`, `JwtAuthenticationFilter` |
| **Authorization (RBAC)** | Strict `USER` vs `ADMIN` roles; **Single-ADMIN invariant** enforced in DB | `SecurityConfig`, `@PreAuthorize`, `AdminBootstrapRunner`, `AdminService` |
| **Resource Isolation** | Every document, chat, analysis, comparison, and report query is scoped by `userId` + negative caching | `DocumentService`, `AssistantService`, `ResilientCacheService` |
| **Rate Limiting** | Redis-backed Token Bucket (`auth`: 15 burst, `ai`: 25 burst, `api`: 120 burst) with in-memory fallback | `TokenBucketRateLimiter`, `RateLimitFilter` |
| **GenAI Guardrails** | Blocks prompt injection, system-prompt extraction, off-topic general LLM abuse; redacts PII before cloud LLMs; daily token quota | `AiGuardrailService`, `PromptSafetyUtils`, `AiQuotaService` |
| **Observability** | `X-Request-Id` MDC correlation, Micrometer/Prometheus metrics, Queue/DLQ gauges, Admin Console (`/admin`) | `CorrelationIdFilter`, `AiMetricsService`, `AdminController` |
