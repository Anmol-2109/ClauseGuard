package com.contractai.rag.vector;

import java.util.List;
import java.util.UUID;

public interface VectorIndexPort {
    void upsert(List<VectorRecord> records);
    List<VectorHit> search(float[] queryVector, VectorSearchFilter filter, int topK);
    void deleteByDocumentId(UUID userId, UUID documentId);
}
