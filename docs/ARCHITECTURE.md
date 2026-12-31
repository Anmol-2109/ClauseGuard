# Architecture & Operations Guide

## 1. System Overview
**Contract Intelligence & Compliance Assistant** is a modular monolith built with **Java 17**, **Spring Boot 3.4.5**, **Spring AI 1.0.0**, **PostgreSQL 16 + Flyway**, **Qdrant**, **Apache Lucene BM25**, **Redis**, **MinIO (S3)**, and **Next.js 15 (TypeScript)**.

## 2. Provider-Agnostic AI Layer
Both `ChatModel` and `EmbeddingModel` are routed dynamically in `com.contractai.ai.AiProviderConfig` using `.env` variables:
- **Local Ollama (Default)**: `LLM_PROVIDER=ollama`, `LLM_MODEL=llama3.1:8b`, `EMBEDDING_PROVIDER=ollama`, `EMBEDDING_MODEL=nomic-embed-text`
- **OpenAI**: `LLM_PROVIDER=openai`, `EMBEDDING_PROVIDER=openai`, `OPENAI_API_KEY=sk-...`
- **Google Gemini (OpenAI-compatible)**: `LLM_PROVIDER=openai-compatible`, `OPENAI_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai`, `OPENAI_API_KEY=AIza...`
- **Anthropic Claude**: `LLM_PROVIDER=anthropic`, `ANTHROPIC_API_KEY=sk-ant-...`

## 3. Multi-Agent & MCP Architecture
- **Supervisor Agent**: Classifies tasks (`SIMPLE_QA`, `CONTRACT_ANALYSIS`, `RISK_ASSESSMENT`, `COMPLIANCE_CHECK`, `CONTRACT_COMPARISON`, `FULL_REVIEW`), executes independent specialist agents in parallel and dependent agents sequentially, and performs bounded reflection/re-retrieval.
- **6 Specialist Agents**: `ContractAgent`, `PolicyAgent`, `RegulatoryAgent`, `RiskAgent`, `ComplianceAgent`, `DraftingAgent`.
- **6 Shared MCP Server Groups**: `DOCUMENT`, `RAG`, `REGULATORY`, `COMPLIANCE`, `RISK`, `DATABASE` registered in `McpClientRegistry` with per-agent permission scopes and database-persisted invocation traces (`tool_invocations`).

## 4. Advanced RAG Pipeline
1. **Structure-Aware Chunking**: `LegalChunkerService` splits contracts along legal section/clause boundaries into `PARENT` and overlapping `CHILD` chunks (`document_chunks`).
2. **Dual Indexing**: `QdrantVectorIndexService` (dense) + `LuceneBm25IndexService` (sparse BM25) with mandatory server-side `user_id` filters.
3. **Hybrid Retrieval**: `HybridRetrievalService` combines dense + BM25 via configurable Reciprocal Rank Fusion (RRF), reranks via `RerankerService`, and expands parent context.
4. **Evaluation**: `RagEvaluationService` benchmarks `DENSE_ONLY`, `BM25_ONLY`, `HYBRID_RRF`, and `HYBRID_RRF_RERANK` on Recall@K, Precision@K, MRR, NDCG@K, and latency.

## 5. Observability
- Prometheus scrapes `/actuator/prometheus` (`docker/prometheus/prometheus.yml`).
- `AiMetricsService` exports bounded-cardinality metrics (`ci.agent.executions`, `ci.mcp.tool.calls`, `ci.rag.retrieval.duration`, `ci.ai.tokens.estimated`, `ci.ai.cost.usd`).
