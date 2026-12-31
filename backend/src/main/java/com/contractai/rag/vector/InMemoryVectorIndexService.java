package com.contractai.rag.vector;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(name = "app.rag.vector-store", havingValue = "in-memory")
public class InMemoryVectorIndexService implements VectorIndexPort {

    private final Map<UUID, VectorRecord> store = new ConcurrentHashMap<>();

    @Override
    public void upsert(List<VectorRecord> records) {
        for (VectorRecord record : records) {
            store.put(record.chunkId(), record);
        }
    }

    @Override
    public List<VectorHit> search(float[] queryVector, VectorSearchFilter filter, int topK) {
        return store.values().stream()
                .filter(r -> matches(r.payload(), filter))
                .map(r -> new VectorHit(r.chunkId(), cosineSimilarity(queryVector, r.vector())))
                .sorted(Comparator.comparingDouble(VectorHit::score).reversed())
                .limit(topK)
                .toList();
    }

    @Override
    public void deleteByDocumentId(UUID userId, UUID documentId) {
        store.entrySet().removeIf(e ->
                userId.toString().equals(e.getValue().payload().get("user_id"))
                        && documentId.toString().equals(e.getValue().payload().get("document_id"))
        );
    }

    public void clear() {
        store.clear();
    }

    private boolean matches(Map<String, Object> payload, VectorSearchFilter f) {
        if (!f.userId().toString().equals(payload.get("user_id"))) return false;
        if (f.documentId() != null && !f.documentId().toString().equals(payload.get("document_id"))) return false;
        if (f.documentType() != null && !f.documentType().equals(payload.get("document_type"))) return false;
        if (f.jurisdiction() != null && !f.jurisdiction().equals(payload.get("jurisdiction"))) return false;
        if (f.clauseCategory() != null && !f.clauseCategory().equals(payload.get("clause_category"))) return false;
        return true;
    }

    private double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) return 0.0;
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0.0 : dot / denom;
    }
}
