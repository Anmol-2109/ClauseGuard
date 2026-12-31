package com.contractai.mcp.servers;

import com.contractai.mcp.*;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.DocumentChunkRepository;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RiskMcpServer implements McpToolProvider {

    private static final List<String> RISK_DIMENSIONS = List.of(
            "FINANCIAL", "LIABILITY", "TERMINATION", "CONFIDENTIALITY",
            "INTELLECTUAL_PROPERTY", "DATA_PROTECTION", "OPERATIONAL",
            "DISPUTE_RESOLUTION", "AMBIGUOUS_OBLIGATION"
    );

    private final DocumentChunkRepository chunkRepository;

    public RiskMcpServer(DocumentChunkRepository chunkRepository) {
        this.chunkRepository = chunkRepository;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.RISK;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition("get_risk_framework", group(),
                        "Return the deterministic 1-5 severity x 1-5 likelihood risk scoring framework",
                        Map.of()),
                new McpToolDefinition("calculate_risk_score", group(),
                        "Deterministically compute risk score (severity * likelihood) and risk band",
                        Map.of("severity", "integer 1-5", "likelihood", "integer 1-5")),
                new McpToolDefinition("identify_risky_clauses", group(),
                        "Scan extracted contract clauses for high-risk legal patterns with citations",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("classify_contract_risk", group(),
                        "Classify a clause into a risk dimension and compute its deterministic score",
                        Map.of("clauseText", "string (required)", "severity", "integer 1-5", "likelihood", "integer 1-5"))
        );
    }

    @Override
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        return switch (toolName) {
            case "get_risk_framework" -> Map.of(
                    "severityScale", "1 (Minimal) to 5 (Severe)",
                    "likelihoodScale", "1 (Rare) to 5 (Almost Certain)",
                    "formula", "baseScore = severity * likelihood (range 1..25)",
                    "bands", Map.of("LOW", "1-5", "MEDIUM", "6-11", "HIGH", "12-19", "CRITICAL", "20-25"),
                    "dimensions", RISK_DIMENSIONS
            );
            case "calculate_risk_score" -> {
                int sev = clamp(parseInt(args.get("severity"), 3), 1, 5);
                int lik = clamp(parseInt(args.get("likelihood"), 3), 1, 5);
                yield scoreRecord(sev, lik);
            }
            case "identify_risky_clauses" -> {
                UUID docId = UUID.fromString(Objects.requireNonNull(args.get("documentId")).toString());
                List<DocumentChunkEntity> parents = chunkRepository
                        .findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(docId, userId, "PARENT");
                List<Map<String, Object>> findings = new ArrayList<>();
                for (DocumentChunkEntity c : parents) {
                    String lower = c.getContent().toLowerCase(Locale.ROOT);
                    if (lower.contains("without notice") || lower.contains("sole discretion")
                            || lower.contains("unlimited liability") || lower.contains("indemnify")
                            || lower.contains("automatic renewal") || lower.contains("auto-renew")
                            || lower.contains("waive") || lower.contains("non-compete")) {
                        citationsOut.add(new McpCitation(
                                c.getDocumentId(), "Contract", c.getDocumentVersionId(),
                                c.getPageNumber(), c.getClauseId(), c.getContent()));
                        int sev = lower.contains("unlimited liability") || lower.contains("without notice") ? 4 : 3;
                        int lik = 3;
                        findings.add(Map.of(
                                "clauseId", c.getClauseId() != null ? c.getClauseId() : "N/A",
                                "category", c.getClauseCategory() != null ? c.getClauseCategory() : "GENERAL",
                                "pageNumber", c.getPageNumber(),
                                "score", scoreRecord(sev, lik),
                                "excerpt", c.getContent()
                        ));
                    }
                }
                yield findings;
            }
            case "classify_contract_risk" -> {
                String text = Objects.requireNonNull(args.get("clauseText")).toString();
                int sev = clamp(parseInt(args.get("severity"), 3), 1, 5);
                int lik = clamp(parseInt(args.get("likelihood"), 3), 1, 5);
                String category = classifyDimension(text);
                yield Map.of("category", category, "score", scoreRecord(sev, lik));
            }
            default -> throw new IllegalArgumentException("Unknown Risk MCP tool: " + toolName);
        };
    }

    public static Map<String, Object> scoreRecord(int severity, int likelihood) {
        int score = severity * likelihood;
        String band = score >= 20 ? "CRITICAL" : score >= 12 ? "HIGH" : score >= 6 ? "MEDIUM" : "LOW";
        return Map.of("severity", severity, "likelihood", likelihood, "score", score, "band", band);
    }

    private String classifyDimension(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("liability") || lower.contains("damages")) return "LIABILITY";
        if (lower.contains("terminat")) return "TERMINATION";
        if (lower.contains("confidential")) return "CONFIDENTIALITY";
        if (lower.contains("intellectual property") || lower.contains("copyright")) return "INTELLECTUAL_PROPERTY";
        if (lower.contains("data") || lower.contains("privacy")) return "DATA_PROTECTION";
        if (lower.contains("payment") || lower.contains("fee") || lower.contains("penalty")) return "FINANCIAL";
        if (lower.contains("arbitration") || lower.contains("dispute")) return "DISPUTE_RESOLUTION";
        return "AMBIGUOUS_OBLIGATION";
    }

    private int parseInt(Object val, int fallback) {
        if (val == null) return fallback;
        return Integer.parseInt(val.toString());
    }

    private int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
