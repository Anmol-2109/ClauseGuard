package com.contractai.agents.specialists;

import com.contractai.agents.*;
import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;
import com.contractai.mcp.McpClientRegistry;
import com.contractai.mcp.McpToolResult;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class PolicyAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;

    public PolicyAgent(McpClientRegistry mcpClient) {
        this.mcpClient = mcpClient;
    }

    @Override
    public AgentRole role() {
        return AgentRole.POLICY;
    }

    @Override
    public String systemPrompt() {
        return "You are the Policy Agent. Retrieve user-supplied policy requirements and templates. Never invent company policies.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        McpToolResult policyRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "search_policy_documents", Map.of("query", request.goal(), "topK", 5));

        if (policyRes.citations() != null) citations.addAll(policyRes.citations());
        findings.put("policyMatches", policyRes.data());
        findings.put("explicitRequirements", request.requirements() != null ? request.requirements() : List.of());

        boolean hasPolicyDocs = !citations.isEmpty() || (request.requirements() != null && !request.requirements().isEmpty());
        String summary = hasPolicyDocs
                ? "Retrieved " + citations.size() + " policy passage(s) and "
                        + (request.requirements() != null ? request.requirements().size() : 0) + " explicit requirement(s)."
                : "No user-uploaded policy documents found; baseline contract checklist will be used if compliance is requested.";

        return new AgentResult(
                request.taskId(), role(), AgentResult.Status.SUCCESS,
                summary, findings, citations, true, null,
                (System.nanoTime() - start) / 1_000_000L
        );
    }
}
