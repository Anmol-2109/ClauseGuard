-- Phase 2: Document Intelligence, Versioning, Extracted Pages, and Metadata

CREATE TABLE documents (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title               VARCHAR(255) NOT NULL,
    document_type       VARCHAR(50)  NOT NULL DEFAULT 'CONTRACT', -- CONTRACT | POLICY | REGULATORY | TEMPLATE
    current_version_id  UUID,
    searchable          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_documents_user_id ON documents(user_id);
CREATE INDEX idx_documents_user_type ON documents(user_id, document_type);

CREATE TABLE document_versions (
    id                  UUID PRIMARY KEY,
    document_id         UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    version_number      INT          NOT NULL,
    original_filename   VARCHAR(255) NOT NULL,
    content_type        VARCHAR(120) NOT NULL,
    file_size_bytes     BIGINT       NOT NULL,
    checksum_sha256     VARCHAR(64)  NOT NULL,
    storage_key         VARCHAR(500) NOT NULL,
    status              VARCHAR(40)  NOT NULL DEFAULT 'UPLOADED',
    error_message       TEXT,
    page_count          INT          NOT NULL DEFAULT 0,
    extracted_text      TEXT,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    UNIQUE (document_id, version_number)
);

CREATE INDEX idx_doc_versions_document_id ON document_versions(document_id);
CREATE INDEX idx_doc_versions_checksum ON document_versions(checksum_sha256);

CREATE TABLE document_pages (
    id                  UUID PRIMARY KEY,
    document_version_id UUID NOT NULL REFERENCES document_versions(id) ON DELETE CASCADE,
    page_number         INT  NOT NULL,
    heading             VARCHAR(255),
    content             TEXT NOT NULL,
    UNIQUE (document_version_id, page_number)
);

CREATE INDEX idx_doc_pages_version_id ON document_pages(document_version_id);

CREATE TABLE document_metadata (
    document_version_id     UUID PRIMARY KEY REFERENCES document_versions(id) ON DELETE CASCADE,
    agreement_type          VARCHAR(100),
    parties_json            TEXT,
    effective_date          VARCHAR(50),
    expiration_date         VARCHAR(50),
    governing_jurisdiction  VARCHAR(150),
    clause_categories_json  TEXT,
    summary_notes           TEXT,
    updated_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
