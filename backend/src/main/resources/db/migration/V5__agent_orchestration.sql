-- Phase 5: Multi-Agent Orchestration State & Task Tracking

CREATE TABLE agent_executions (
    id                  UUID PRIMARY KEY,
    user_id             UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id         UUID         REFERENCES documents(id) ON DELETE SET NULL,
    goal                TEXT         NOT NULL,
    task_type           VARCHAR(50)  NOT NULL,
    status              VARCHAR(30)  NOT NULL,
    plan_json           TEXT,
    final_response_json TEXT,
    total_steps         INT          NOT NULL DEFAULT 0,
    total_tool_calls    INT          NOT NULL DEFAULT 0,
    retries_used        INT          NOT NULL DEFAULT 0,
    estimated_tokens    INT          NOT NULL DEFAULT 0,
    duration_ms         BIGINT       NOT NULL DEFAULT 0,
    error_message       TEXT,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_agent_exec_user ON agent_executions(user_id, created_at DESC);

CREATE TABLE agent_tasks (
    id                  UUID PRIMARY KEY,
    execution_id        UUID         NOT NULL REFERENCES agent_executions(id) ON DELETE CASCADE,
    agent_role          VARCHAR(40)  NOT NULL,
    task_description    TEXT         NOT NULL,
    depends_on_json     TEXT,
    status              VARCHAR(30)  NOT NULL,
    findings_json       TEXT,
    citations_json      TEXT,
    evidence_sufficient BOOLEAN      NOT NULL DEFAULT TRUE,
    duration_ms         BIGINT       NOT NULL DEFAULT 0,
    error_message       TEXT,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_agent_tasks_exec ON agent_tasks(execution_id);
