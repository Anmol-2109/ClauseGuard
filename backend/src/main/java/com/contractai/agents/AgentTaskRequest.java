package com.contractai.agents;

import com.contractai.mcp.AgentRole;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AgentTaskRequest(
        UUID taskId,
        UUID executionId,
        UUID userId,
        UUID documentId,
        UUID targetDocumentId,
        String goal,
        String jurisdiction,
        List<String> requirements,
        Map<AgentRole, AgentResult> priorResults,
        String conversationHistory
) {
    public AgentTaskRequest(
            UUID taskId,
            UUID executionId,
            UUID userId,
            UUID documentId,
            UUID targetDocumentId,
            String goal,
            String jurisdiction,
            List<String> requirements,
            Map<AgentRole, AgentResult> priorResults
    ) {
        this(taskId, executionId, userId, documentId, targetDocumentId,
                goal, jurisdiction, requirements, priorResults, null);
    }
}
