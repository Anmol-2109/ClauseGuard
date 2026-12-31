package com.contractai.mcp.servers;

import com.contractai.mcp.*;
import com.contractai.rag.HybridRetrievalService;
import com.contractai.rag.HybridRetrievalService.RetrievalMode;
import com.contractai.rag.RetrievedEvidence;
import com.contractai.rag.vector.VectorSearchFilter;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class ComplianceMcpServer implements McpToolProvider {

    private static final List<String> DEFAULT_CONTRACT_CHECKLIST = List.of(
            "Clear termination notice period and exit rights",
            "Reasonable limitation of liability cap",
            "Mutual confidentiality obligations",
            "Explicit governing law and dispute resolution venue",
            "Data protection and privacy safeguards"
    );

    private final HybridRetrievalService retrievalService;

    public ComplianceMcpServer(HybridRetrievalService retrievalService) {
        this.retrievalService = retrievalService;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.COMPLIANCE;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition("retrieve_compliance_checklist", group(),
                        "Return baseline compliance checklist requirements", Map.of()),
                new McpToolDefinition("compare_contract_with_policy", group(),
                        "Cross-reference a contract against a list of policy requirements",
                        Map.of("documentId", "UUID (required)", "requirements", "List<String> (optional)")),
                new McpToolDefinition("compare_contract_with_regulation", group(),
                        "Cross-reference a contract against regulatory requirements for a jurisdiction",
                        Map.of("documentId", "UUID (required)", "jurisdiction", "string (optional)")),
                new McpToolDefinition("generate_compliance_matrix", group(),
                        "Build a structured compliance matrix with evidence citations",
                        Map.of("documentId", "UUID (required)", "requirements", "List<String> (optional)")),
                new McpToolDefinition("identify_missing_requirements", group(),
                        "Identify requirements with no supporting evidence in the contract",
                        Map.of("documentId", "UUID (required)", "requirements", "List<String> (optional)"))
        );
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        if ("retrieve_compliance_checklist".equals(toolName)) {
            return DEFAULT_CONTRACT_CHECKLIST;
        }

        UUID documentId = UUID.fromString(Objects.requireNonNull(args.get("documentId")).toString());
        List<String> requirements = args.get("requirements") instanceof List<?> rawList && !rawList.isEmpty()
                ? rawList.stream().map(Object::toString).toList()
                : DEFAULT_CONTRACT_CHECKLIST;

        List<Map<String, Object>> matrix = new ArrayList<>();
        VectorSearchFilter filter = new VectorSearchFilter(userId, documentId, null, null, null);

        for (String req : requirements) {
            List<RetrievedEvidence> evidence = retrievalService.retrieve(req, filter, 2, RetrievalMode.HYBRID_RRF_RERANK);
            if (evidence.isEmpty()) {
                matrix.add(Map.of(
                        "requirement", req,
                        "finding", "POTENTIAL_GAP",
                        "contractEvidence", "No matching clause found",
                        "explanation", "No supporting passage was retrieved for this requirement."
                ));
            } else {
                RetrievedEvidence top = evidence.get(0);
                citationsOut.add(new McpCitation(
                        top.documentId(), top.documentTitle(), top.documentVersionId(),
                        top.pageNumber(), top.clauseId(), top.snippet()));
                String finding = top.finalScore() >= 0.35 ? "MEETS" : "UNCLEAR";
                String clauseRef = top.clauseId() != null ? top.clauseId() + " (Page " + top.pageNumber() + ")" : "Page " + top.pageNumber();
                String explanation = "MEETS".equals(finding)
                        ? "This requirement is addressed in " + clauseRef + "."
                        : "Related language appears in " + clauseRef + ", but it may be incomplete or ambiguous—manual review is recommended.";
                matrix.add(Map.of(
                        "requirement", req,
                        "finding", finding,
                        "contractEvidence", top.snippet(),
                        "pageNumber", top.pageNumber(),
                        "clauseId", top.clauseId() != null ? top.clauseId() : "N/A",
                        "explanation", explanation
                ));
            }
        }

        if ("identify_missing_requirements".equals(toolName)) {
            return matrix.stream().filter(r -> !"MEETS".equals(r.get("finding"))).toList();
        }
        return matrix;
    }
}
