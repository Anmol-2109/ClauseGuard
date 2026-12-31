package com.contractai.agents.specialists;

import com.contractai.agents.*;
import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;
import com.contractai.mcp.McpClientRegistry;
import com.contractai.mcp.McpToolResult;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RegulatoryAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;

    public RegulatoryAgent(McpClientRegistry mcpClient) {
        this.mcpClient = mcpClient;
    }

    @Override
    public AgentRole role() {
        return AgentRole.REGULATORY;
    }

    @Override
    public String systemPrompt() {
        return "You are the Regulatory Agent. Identify applicable jurisdiction and verify authoritative regulatory sources. Never fabricate laws or legal citations.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        String jurisdiction = request.jurisdiction() != null && !request.jurisdiction().isBlank()
                ? request.jurisdiction()
                : "Unspecified";

        McpToolResult regSearch = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "search_regulations", Map.of("query", request.goal(), "jurisdiction", jurisdiction));
        McpToolResult dateCheck = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "check_regulation_effective_date", Map.of("jurisdiction", jurisdiction));

        if (regSearch.citations() != null) citations.addAll(regSearch.citations());
        findings.put("jurisdiction", jurisdiction);
        findings.put("regulatorySearch", regSearch.data());
        findings.put("effectiveDateCheck", dateCheck.data());

        String summary = citations.isEmpty()
                ? "Jurisdiction: " + jurisdiction + ". No authoritative regulatory reference documents uploaded; statutory compliance cannot be guaranteed."
                : "Jurisdiction: " + jurisdiction + ". Retrieved " + citations.size() + " regulatory passage(s).";

        return new AgentResult(
                request.taskId(), role(), AgentResult.Status.SUCCESS,
                summary, findings, citations, true, null,
                (System.nanoTime() - start) / 1_000_000L
        );
    }
}
