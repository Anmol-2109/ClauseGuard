package com.contractai.mcp.servers;

import com.contractai.document.DocumentService;
import com.contractai.document.dto.DocumentDetailResponse;
import com.contractai.mcp.*;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.DocumentChunkRepository;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DocumentMcpServer implements McpToolProvider {

    private final DocumentService documentService;
    private final DocumentChunkRepository chunkRepository;

    public DocumentMcpServer(DocumentService documentService, DocumentChunkRepository chunkRepository) {
        this.documentService = documentService;
        this.chunkRepository = chunkRepository;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.DOCUMENT;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition("get_document_details", group(),
                        "Retrieve document details, current version, metadata, and pages",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("get_document_processing_status", group(),
                        "Check ingestion and indexing status of a document",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("extract_document_text", group(),
                        "Extract page-by-page text from an uploaded document",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("extract_document_metadata", group(),
                        "Get extracted agreement type, parties, dates, jurisdiction, and clause categories",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("extract_contract_clauses", group(),
                        "Extract structured parent clauses with clause IDs, categories, and page numbers",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("compare_document_versions", group(),
                        "List and compare versions or two documents at clause level",
                        Map.of("documentId", "UUID (required)", "targetDocumentId", "UUID (optional)"))
        );
    }

    @Override
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        UUID docId = requireUuid(args, "documentId");

        return switch (toolName) {
            case "get_document_details" -> documentService.getDocument(userId, docId);
            case "get_document_processing_status" -> documentService.getStatus(userId, docId);
            case "extract_document_text" -> {
                DocumentDetailResponse doc = documentService.getDocument(userId, docId);
                doc.pages().forEach(p -> citationsOut.add(new McpCitation(
                        doc.id(), doc.title(),
                        doc.currentVersion() != null ? doc.currentVersion().id() : null,
                        p.pageNumber(), null, truncate(p.content(), 240))));
                yield doc.pages();
            }
            case "extract_document_metadata" -> documentService.getDocument(userId, docId).metadata();
            case "extract_contract_clauses" -> {
                DocumentDetailResponse doc = documentService.getDocument(userId, docId);
                List<DocumentChunkEntity> clauses = chunkRepository
                        .findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(docId, userId, "PARENT");
                for (DocumentChunkEntity c : clauses) {
                    citationsOut.add(new McpCitation(
                            doc.id(), doc.title(), c.getDocumentVersionId(),
                            c.getPageNumber(), c.getClauseId(), truncate(c.getContent(), 240)));
                }
                yield clauses.stream().map(c -> Map.of(
                        "clauseChunkId", c.getId(),
                        "clauseId", c.getClauseId() != null ? c.getClauseId() : "N/A",
                        "category", c.getClauseCategory() != null ? c.getClauseCategory() : "GENERAL",
                        "heading", c.getHeading() != null ? c.getHeading() : "",
                        "pageNumber", c.getPageNumber(),
                        "content", c.getContent()
                )).toList();
            }
            case "compare_document_versions" -> {
                UUID targetId = args.get("targetDocumentId") != null
                        ? UUID.fromString(args.get("targetDocumentId").toString())
                        : null;
                if (targetId == null) {
                    yield documentService.listVersions(userId, docId);
                }
                var baseClauses = chunkRepository.findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(docId, userId, "PARENT");
                var targetClauses = chunkRepository.findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(targetId, userId, "PARENT");
                yield Map.of("baseDocumentId", docId, "targetDocumentId", targetId,
                        "baseClauseCount", baseClauses.size(), "targetClauseCount", targetClauses.size(),
                        "baseClauses", baseClauses.stream().map(DocumentChunkEntity::getHeading).toList(),
                        "targetClauses", targetClauses.stream().map(DocumentChunkEntity::getHeading).toList());
            }
            default -> throw new IllegalArgumentException("Unknown Document MCP tool: " + toolName);
        };
    }

    private UUID requireUuid(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val == null) throw new IllegalArgumentException("Missing required argument: " + key);
        return UUID.fromString(val.toString());
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
