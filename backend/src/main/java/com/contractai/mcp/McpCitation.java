package com.contractai.mcp;

import java.util.UUID;

public record McpCitation(
        UUID documentId,
        String documentTitle,
        UUID documentVersionId,
        int pageNumber,
        String clauseId,
        String snippet
) {}
