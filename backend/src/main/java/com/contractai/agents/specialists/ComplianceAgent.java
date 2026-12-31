package com.contractai.agents.specialists;

import com.contractai.agents.*;
import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;
import com.contractai.mcp.McpClientRegistry;
import com.contractai.mcp.McpToolResult;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ComplianceAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;

    public ComplianceAgent(McpClientRegistry mcpClient) {
        this.mcpClient = mcpClient;
    }

    @Override
    public AgentRole role() {
        return AgentRole.COMPLIANCE;
    }

    @Override
    public String systemPrompt() {
        return "You are the Compliance Agent. Cross-reference extracted contract clauses against policy and regulatory requirements, and build an evidence-backed compliance matrix.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        if (request.documentId() == null) {
            return new AgentResult(request.taskId(), role(), AgentResult.Status.PARTIAL,
                    "No documentId provided for compliance matrix.", findings, citations, false,
                    "Missing documentId", (System.nanoTime() - start) / 1_000_000L);
        }

        Map<String, Object> args = new HashMap<>();
        args.put("documentId", request.documentId().toString());
        if (request.requirements() != null && !request.requirements().isEmpty()) {
            args.put("requirements", request.requirements());
        }

        McpToolResult matrixRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "generate_compliance_matrix", args);

        if (matrixRes.citations() != null) citations.addAll(matrixRes.citations());
        findings.put("complianceMatrix", matrixRes.data());
        findings.put("disclaimer", "Compliance checks reflect retrieved evidence only and do not constitute legal certification.");

        int rows = matrixRes.data() instanceof List<?> l ? l.size() : 0;
        return new AgentResult(
                request.taskId(), role(), AgentResult.Status.SUCCESS,
                "Generated compliance matrix across " + rows + " requirement(s).",
                findings, citations, true, null,
                (System.nanoTime() - start) / 1_000_000L
        );
    }
}
