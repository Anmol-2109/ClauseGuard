package com.contractai.rag;

import java.util.UUID;

public record RetrievedEvidence(
        UUID chunkId,
        UUID parentChunkId,
        UUID documentId,
        String documentTitle,
        UUID documentVersionId,
        int pageNumber,
        String clauseId,
        String clauseCategory,
        String heading,
        String snippet,
        String parentContext,
        double denseScore,
        double bm25Score,
        double rrfScore,
        double finalScore
) {}
