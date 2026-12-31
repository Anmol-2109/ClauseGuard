package com.contractai.rag.vector;

import java.util.UUID;

public record VectorSearchFilter(
        UUID userId,
        UUID documentId,
        String documentType,
        String jurisdiction,
        String clauseCategory
) {
    public VectorSearchFilter {
        if (userId == null) {
            throw new IllegalArgumentException("userId is mandatory for tenant-isolated retrieval");
        }
    }
}
