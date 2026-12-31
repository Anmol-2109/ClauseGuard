package com.contractai.mcp.servers;

import com.contractai.audit.AuditLogRepository;
import com.contractai.audit.AuditService;
import com.contractai.document.DocumentService;
import com.contractai.mcp.*;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DatabaseMcpServer implements McpToolProvider {

    private final DocumentService documentService;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;

    public DatabaseMcpServer(
            DocumentService documentService,
            AuditLogRepository auditLogRepository,
            AuditService auditService
    ) {
        this.documentService = documentService;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
    }

    @Override
    public McpServerGroup group() {
        return McpServerGroup.DATABASE;
    }

    @Override
    public List<McpToolDefinition> definitions() {
        return List.of(
                new McpToolDefinition("get_user_documents", group(),
                        "List documents owned by the authenticated user", Map.of()),
                new McpToolDefinition("get_document_metadata", group(),
                        "Fetch extracted metadata for an owned document",
                        Map.of("documentId", "UUID (required)")),
                new McpToolDefinition("get_analysis_history", group(),
                        "Fetch recent audit and analysis activity for the authenticated user", Map.of()),
                new McpToolDefinition("create_audit_record", group(),
                        "Record an authorized audit trail entry for the current user",
                        Map.of("action", "string (required)", "resourceType", "string", "resourceId", "string"))
        );
    }

    @Override
    public Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut) {
        return switch (toolName) {
            case "get_user_documents" -> documentService.listDocuments(userId, null, null);
            case "get_document_metadata" -> {
                UUID docId = UUID.fromString(Objects.requireNonNull(args.get("documentId")).toString());
                yield documentService.getDocument(userId, docId).metadata();
            }
            case "get_analysis_history" -> auditLogRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId);
            case "create_audit_record" -> {
                String action = Objects.requireNonNull(args.get("action"), "action is required").toString();
                String resourceType = args.get("resourceType") != null ? args.get("resourceType").toString() : null;
                String resourceId = args.get("resourceId") != null ? args.get("resourceId").toString() : null;
                auditService.record(userId, action, resourceType, resourceId, "Recorded via Database MCP");
                yield Map.of("recorded", true, "action", action);
            }
            default -> throw new IllegalArgumentException("Unknown Database MCP tool: " + toolName);
        };
    }
}
