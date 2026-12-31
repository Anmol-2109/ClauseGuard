package com.contractai.mcp.servers;

import com.contractai.mcp.*;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.DocumentChunkRepository;
import com.contractai.rag.HybridRetrievalService;
import com.contractai.rag.HybridRetrievalService.RetrievalMode;
import com.contractai.rag.RetrievedEvidence;
import com.contractai.rag.vector.VectorSearchFilter;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class RagMcpServer implements McpToolProvider {

    private final HybridRetrievalService retrievalService;
    private final DocumentChunkRepository chunkRepository;

    public RagMcpServer(HybridRetrievalService retrievalService, DocumentChunkRepository chunkRepository) {
        this.retrievalService = retrievalService;
        this.chunkRepository = chunkRepository;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.RAG;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        Map<String, String> searchSchema = Map.of(
                "query", "string (required)",
                "documentId", "UUID (optional)",
                "jurisdiction", "string (optional)",
                "clauseCategory", "string (optional)",
                "topK", "integer (optional, default 5)"
        );
        return List.of(
                new McpToolDefinition("search_contract_documents", group(),
                        "Hybrid search over user's CONTRACT documents with reranking", searchSchema),
                new McpToolDefinition("search_policy_documents", group(),
                        "Hybrid search over user's POLICY documents with reranking", searchSchema),
                new McpToolDefinition("search_regulatory_documents", group(),
                        "Hybrid search over user's REGULATORY reference documents", searchSchema),
                new McpToolDefinition("hybrid_search", group(),
                        "Hybrid dense + BM25 + RRF + reranking search across user's documents", searchSchema),
                new McpToolDefinition("dense_search", group(),
                        "Semantic vector search across user's documents", searchSchema),
                new McpToolDefinition("keyword_search", group(),
                        "Exact BM25 keyword search across user's documents", searchSchema),
                new McpToolDefinition("retrieve_parent_document", group(),
                        "Retrieve parent clause/section context for a child chunkId",
                        Map.of("chunkId", "UUID (required)")),
                new McpToolDefinition("get_source_passages", group(),
                        "Fetch verified source passages by query and optional documentId", searchSchema)
        );
    }

    @Override
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        if ("retrieve_parent_document".equals(toolName)) {
            UUID chunkId = UUID.fromString(Objects.requireNonNull(args.get("chunkId")).toString());
            DocumentChunkEntity chunk = chunkRepository.findById(chunkId)
                    .filter(c -> c.getUserId().equals(userId))
                    .orElseThrow(() -> new IllegalArgumentException("Chunk not found or unauthorized"));
            DocumentChunkEntity parent = chunk.getParentChunkId() != null
                    ? chunkRepository.findById(chunk.getParentChunkId()).orElse(chunk)
                    : chunk;
            return Map.of(
                    "parentChunkId", parent.getId(),
                    "pageNumber", parent.getPageNumber(),
                    "clauseId", parent.getClauseId() != null ? parent.getClauseId() : "",
                    "content", parent.getContent()
            );
        }

        String query = Objects.requireNonNull(args.get("query"), "query is required").toString();
        UUID documentId = args.get("documentId") != null ? UUID.fromString(args.get("documentId").toString()) : null;
        String jurisdiction = args.get("jurisdiction") != null ? args.get("jurisdiction").toString() : null;
        String clauseCategory = args.get("clauseCategory") != null ? args.get("clauseCategory").toString() : null;
        int topK = args.get("topK") != null ? Integer.parseInt(args.get("topK").toString()) : 5;

        String docType = switch (toolName) {
            case "search_contract_documents" -> "CONTRACT";
            case "search_policy_documents" -> "POLICY";
            case "search_regulatory_documents" -> "REGULATORY";
            default -> args.get("documentType") != null ? args.get("documentType").toString() : null;
        };

        RetrievalMode mode = switch (toolName) {
            case "dense_search" -> RetrievalMode.DENSE_ONLY;
            case "keyword_search" -> RetrievalMode.BM25_ONLY;
            default -> RetrievalMode.HYBRID_RRF_RERANK;
        };

        VectorSearchFilter filter = new VectorSearchFilter(userId, documentId, docType, jurisdiction, clauseCategory);
        List<RetrievedEvidence> results = retrievalService.retrieve(query, filter, topK, mode);

        for (RetrievedEvidence e : results) {
            citationsOut.add(new McpCitation(
                    e.documentId(), e.documentTitle(), e.documentVersionId(),
                    e.pageNumber(), e.clauseId(), e.snippet()));
        }
        return results;
    }
}
