-- Phase 3: Advanced RAG Chunks, Parent-Child Hierarchy, and Evaluation Runs

CREATE TABLE document_chunks (
    id                  UUID PRIMARY KEY,
    document_id         UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    document_version_id UUID         NOT NULL REFERENCES document_versions(id) ON DELETE CASCADE,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    parent_chunk_id     UUID         REFERENCES document_chunks(id) ON DELETE CASCADE,
    chunk_level         VARCHAR(20)  NOT NULL, -- PARENT | CHILD
    chunk_index         INT          NOT NULL,
    page_number         INT          NOT NULL,
    clause_id           VARCHAR(100),
    clause_category     VARCHAR(100),
    heading             VARCHAR(255),
    content             TEXT         NOT NULL,
    token_estimate      INT          NOT NULL DEFAULT 0,
    embedding_model     VARCHAR(120),
    embedding_version   VARCHAR(60),
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_doc_chunks_version ON document_chunks(document_version_id);
CREATE INDEX idx_doc_chunks_user_doc ON document_chunks(user_id, document_id);
CREATE INDEX idx_doc_chunks_parent ON document_chunks(parent_chunk_id);

CREATE TABLE evaluation_runs (
    id              UUID PRIMARY KEY,
    user_id         UUID         REFERENCES users(id) ON DELETE SET NULL,
    dataset_name    VARCHAR(150) NOT NULL,
    retrieval_mode  VARCHAR(60)  NOT NULL, -- DENSE_ONLY | BM25_ONLY | HYBRID_RRF | HYBRID_RRF_RERANK
    top_k           INT          NOT NULL,
    recall_at_k     DOUBLE PRECISION NOT NULL,
    precision_at_k  DOUBLE PRECISION NOT NULL,
    mrr             DOUBLE PRECISION NOT NULL,
    ndcg_at_k       DOUBLE PRECISION NOT NULL,
    avg_latency_ms  DOUBLE PRECISION NOT NULL,
    details_json    TEXT,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
