package com.contractai.rag.vector;

import com.contractai.ai.AiProviderProperties;
import com.contractai.rag.RagProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.*;

@Service
@ConditionalOnProperty(name = "app.rag.vector-store", havingValue = "qdrant", matchIfMissing = true)
public class QdrantVectorIndexService implements VectorIndexPort {

    private final RestClient restClient;
    private final String collection;
    private final int dimensions;
    private volatile boolean collectionVerified = false;

    public QdrantVectorIndexService(RagProperties ragProps, AiProviderProperties aiProps) {
        this.collection = ragProps.qdrantCollection() != null ? ragProps.qdrantCollection() : "contract_chunks";
        this.dimensions = aiProps.embedding().dimensions();

        var builder = RestClient.builder().baseUrl(ragProps.qdrantRestUrl());
        if (ragProps.qdrantApiKey() != null && !ragProps.qdrantApiKey().isBlank()) {
            builder.defaultHeader("api-key", ragProps.qdrantApiKey());
        }
        this.restClient = builder.build();
    }

    @Override
    public void upsert(List<VectorRecord> records) {
        if (records.isEmpty()) return;
        ensureCollection();

        List<Map<String, Object>> points = records.stream()
                .map(r -> Map.<String, Object>of(
                        "id", r.chunkId().toString(),
                        "vector", r.vector(),
                        "payload", r.payload()
                ))
                .toList();

        restClient.put()
                .uri("/collections/{c}/points?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("points", points))
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public List<VectorHit> search(float[] queryVector, VectorSearchFilter filter, int topK) {
        ensureCollection();

        List<Map<String, Object>> must = new ArrayList<>();
        must.add(matchTerm("user_id", filter.userId().toString()));
        if (filter.documentId() != null) must.add(matchTerm("document_id", filter.documentId().toString()));
        if (filter.documentType() != null) must.add(matchTerm("document_type", filter.documentType()));
        if (filter.jurisdiction() != null) must.add(matchTerm("jurisdiction", filter.jurisdiction()));
        if (filter.clauseCategory() != null) must.add(matchTerm("clause_category", filter.clauseCategory()));

        Map<String, Object> body = Map.of(
                "vector", queryVector,
                "limit", topK,
                "filter", Map.of("must", must),
                "with_payload", false
        );

        JsonNode res = restClient.post()
                .uri("/collections/{c}/points/search", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        if (res == null || !res.has("result")) return List.of();

        List<VectorHit> hits = new ArrayList<>();
        for (JsonNode item : res.get("result")) {
            hits.add(new VectorHit(
                    UUID.fromString(item.get("id").asText()),
                    item.get("score").asDouble()
            ));
        }
        return hits;
    }

    @Override
    public void deleteByDocumentId(UUID userId, UUID documentId) {
        ensureCollection();
        Map<String, Object> filter = Map.of("must", List.of(
                matchTerm("user_id", userId.toString()),
                matchTerm("document_id", documentId.toString())
        ));
        restClient.post()
                .uri("/collections/{c}/points/delete?wait=true", collection)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("filter", filter))
                .retrieve()
                .toBodilessEntity();
    }

    private Map<String, Object> matchTerm(String key, String value) {
        return Map.of("key", key, "match", Map.of("value", value));
    }

    private synchronized void ensureCollection() {
        if (collectionVerified) return;
        try {
            restClient.get().uri("/collections/{c}", collection).retrieve().toBodilessEntity();
            collectionVerified = true;
        } catch (Exception ex) {
            restClient.put()
                    .uri("/collections/{c}", collection)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("vectors", Map.of("size", dimensions, "distance", "Cosine")))
                    .retrieve()
                    .toBodilessEntity();
            collectionVerified = true;
        }
    }
}
