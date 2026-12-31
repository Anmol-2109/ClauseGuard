package com.contractai.agents;

import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AgentResult(
        UUID taskId,
        AgentRole agentRole,
        Status status,
        String summary,
        Map<String, Object> findings,
        List<McpCitation> citations,
        boolean evidenceSufficient,
        String error,
        long durationMs
) {
    public enum Status {
        SUCCESS,
        PARTIAL,
        FAILED
    }
}
