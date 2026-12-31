package com.contractai.agents.specialists;

import com.contractai.agents.*;
import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;
import com.contractai.mcp.McpClientRegistry;
import com.contractai.mcp.McpToolResult;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RiskAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;

    public RiskAgent(McpClientRegistry mcpClient) {
        this.mcpClient = mcpClient;
    }

    @Override
    public AgentRole role() {
        return AgentRole.RISK;
    }

    @Override
    public String systemPrompt() {
        return "You are the Risk Agent. Identify unfavorable obligations, liability/termination/IP/confidentiality risks, and apply deterministic risk scoring with supporting evidence.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        McpToolResult frameworkRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "get_risk_framework", Map.of());
        findings.put("scoringFramework", frameworkRes.data());

        if (request.documentId() == null) {
            return new AgentResult(request.taskId(), role(), AgentResult.Status.PARTIAL,
                    "No documentId provided for risk assessment.", findings, citations, false,
                    "Missing documentId", (System.nanoTime() - start) / 1_000_000L);
        }

        McpToolResult riskyRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "identify_risky_clauses", Map.of("documentId", request.documentId().toString()));
        if (riskyRes.citations() != null) citations.addAll(riskyRes.citations());

        findings.put("riskFindings", riskyRes.data());

        int count = riskyRes.data() instanceof List<?> list ? list.size() : 0;
        String summary = count > 0
                ? "Identified " + count + " potentially risky clause(s) using deterministic severity x likelihood scoring."
                : "No high-risk pattern triggers matched; manual review of unusual terms is still recommended.";

        return new AgentResult(
                request.taskId(), role(), AgentResult.Status.SUCCESS,
                summary, findings, citations, true, null,
                (System.nanoTime() - start) / 1_000_000L
        );
    }
}
