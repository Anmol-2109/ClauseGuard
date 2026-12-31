package com.contractai.mcp.servers;

import com.contractai.mcp.*;
import com.contractai.rag.HybridRetrievalService;
import com.contractai.rag.HybridRetrievalService.RetrievalMode;
import com.contractai.rag.RetrievedEvidence;
import com.contractai.rag.vector.VectorSearchFilter;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RegulatoryMcpServer implements McpToolProvider {

    private final HybridRetrievalService retrievalService;

    public RegulatoryMcpServer(HybridRetrievalService retrievalService) {
        this.retrievalService = retrievalService;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.REGULATORY;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition("search_regulations", group(),
                        "Search user-uploaded authoritative regulatory documents by jurisdiction",
                        Map.of("query", "string (required)", "jurisdiction", "string (required)")),
                new McpToolDefinition("get_regulation_section", group(),
                        "Retrieve specific regulation section from indexed regulatory sources",
                        Map.of("query", "string (required)", "jurisdiction", "string (optional)")),
                new McpToolDefinition("check_regulation_effective_date", group(),
                        "Check jurisdiction applicability and whether authoritative statutory text is loaded",
                        Map.of("jurisdiction", "string (required)")),
                new McpToolDefinition("get_regulatory_metadata", group(),
                        "Return supported regulatory reference metadata and verification caveats",
                        Map.of("jurisdiction", "string (optional)"))
        );
    }

    @Override
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        String jurisdiction = args.get("jurisdiction") != null ? args.get("jurisdiction").toString() : "Unspecified";

        return switch (toolName) {
            case "search_regulations", "get_regulation_section" -> {
                String query = Objects.requireNonNull(args.get("query"), "query is required").toString();
                VectorSearchFilter filter = new VectorSearchFilter(
                        userId, null, "REGULATORY",
                        "Unspecified".equals(jurisdiction) ? null : jurisdiction,
                        null
                );
                List<RetrievedEvidence> hits = retrievalService.retrieve(query, filter, 5, RetrievalMode.HYBRID_RRF_RERANK);
                hits.forEach(e -> citationsOut.add(new McpCitation(
                        e.documentId(), e.documentTitle(), e.documentVersionId(),
                        e.pageNumber(), e.clauseId(), e.snippet())));

                if (hits.isEmpty()) {
                    yield Map.of(
                            "jurisdiction", jurisdiction,
                            "authoritativeSourcesFound", false,
                            "matches", List.of(),
                            "notice", "No user-uploaded authoritative regulatory document matched for jurisdiction '"
                                    + jurisdiction + "'. Upload an official regulatory reference to ground statutory checks."
                    );
                }
                yield Map.of(
                        "jurisdiction", jurisdiction,
                        "authoritativeSourcesFound", true,
                        "matches", hits
                );
            }
            case "check_regulation_effective_date", "get_regulatory_metadata" -> Map.of(
                    "jurisdiction", jurisdiction,
                    "verificationStatus", "USER_REFERENCE_REQUIRED",
                    "note", "Regulatory applicability depends on effective date and uploaded authoritative sources. Laws are never fabricated."
            );
            default -> throw new IllegalArgumentException("Unknown Regulatory MCP tool: " + toolName);
        };
    }
}
