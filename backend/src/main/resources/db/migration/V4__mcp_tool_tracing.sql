-- Phase 4: MCP Tool Invocation Tracing

CREATE TABLE tool_invocations (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    execution_id    UUID,
    agent_id        VARCHAR(60)  NOT NULL,
    server_group    VARCHAR(60)  NOT NULL,
    tool_name       VARCHAR(100) NOT NULL,
    success         BOOLEAN      NOT NULL,
    duration_ms     BIGINT       NOT NULL,
    error_message   TEXT,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tool_invocations_user ON tool_invocations(user_id, created_at DESC);
CREATE INDEX idx_tool_invocations_exec ON tool_invocations(execution_id);
