-- Phase 6: Core Consumer Product Features

CREATE TABLE conversations (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id     UUID         REFERENCES documents(id) ON DELETE SET NULL,
    title           VARCHAR(255) NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_conversations_user ON conversations(user_id, updated_at DESC);

CREATE TABLE messages (
    id              UUID PRIMARY KEY,
    conversation_id UUID         NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    role            VARCHAR(20)  NOT NULL, -- USER | ASSISTANT
    content         TEXT         NOT NULL,
    citations_json  TEXT,
    execution_id    UUID,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_messages_conv ON messages(conversation_id, created_at ASC);

CREATE TABLE analyses (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id         UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    document_version_id UUID,
    execution_id        UUID,
    analysis_type       VARCHAR(50)  NOT NULL,
    executive_summary   TEXT         NOT NULL,
    result_json         TEXT         NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_analyses_user ON analyses(user_id, created_at DESC);

CREATE TABLE risk_findings (
    id                  UUID PRIMARY KEY,
    analysis_id         UUID         NOT NULL REFERENCES analyses(id) ON DELETE CASCADE,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    risk_title          VARCHAR(255) NOT NULL,
    risk_category       VARCHAR(80)  NOT NULL,
    severity            INT          NOT NULL,
    likelihood          INT          NOT NULL,
    risk_score          INT          NOT NULL,
    risk_band           VARCHAR(30)  NOT NULL,
    clause_id           VARCHAR(100),
    page_number         INT,
    citation_snippet    TEXT,
    explanation         TEXT,
    suggested_action    TEXT,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_risk_findings_analysis ON risk_findings(analysis_id);

CREATE TABLE compliance_checks (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id     UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    jurisdiction    VARCHAR(150),
    execution_id    UUID,
    matrix_json     TEXT         NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_compliance_user ON compliance_checks(user_id, created_at DESC);

CREATE TABLE suggested_amendments (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id         UUID         NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    original_clause     TEXT         NOT NULL,
    concern             TEXT         NOT NULL,
    suggested_wording   TEXT         NOT NULL,
    obligation_change   TEXT,
    assumptions         TEXT,
    approval_status     VARCHAR(30)  NOT NULL DEFAULT 'PENDING', -- PENDING | APPROVED | REJECTED
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_amendments_user_doc ON suggested_amendments(user_id, document_id);

CREATE TABLE generated_reports (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id         UUID         REFERENCES documents(id) ON DELETE SET NULL,
    report_type         VARCHAR(50)  NOT NULL,
    title               VARCHAR(255) NOT NULL,
    content_markdown    TEXT         NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_reports_user ON generated_reports(user_id, created_at DESC);
