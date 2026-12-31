package com.contractai.rag.rerank;

import com.contractai.rag.RagProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.*;

@Service
public class RerankerService {

    private final RagProperties properties;
    private final RestClient cohereClient;

    public RerankerService(RagProperties properties) {
        this.properties = properties;
        this.cohereClient = RestClient.builder()
                .baseUrl("https://api.cohere.com")
                .build();
    }

    public record Candidate(UUID chunkId, String text, double baseScore) {}
    public record RerankedCandidate(UUID chunkId, double rerankScore) {}

    public List<RerankedCandidate> rerank(String query, List<Candidate> candidates, int topN) {
        if (candidates.isEmpty()) return List.of();
        String provider = properties.rerankerProvider() != null
                ? properties.rerankerProvider().trim().toLowerCase(Locale.ROOT)
                : "lexical-cross-scorer";

        if ("none".equals(provider)) {
            return candidates.stream()
                    .limit(topN)
                    .map(c -> new RerankedCandidate(c.chunkId(), c.baseScore()))
                    .toList();
        }

        if ("cohere".equals(provider) && properties.cohereApiKey() != null && !properties.cohereApiKey().isBlank()) {
            try {
                return rerankWithCohere(query, candidates, topN);
            } catch (Exception ignored) {
                // Graceful fallback to deterministic lexical cross-scorer
            }
        }

        return rerankLexical(query, candidates, topN);
    }

    private List<RerankedCandidate> rerankWithCohere(String query, List<Candidate> candidates, int topN) {
        List<String> docs = candidates.stream().map(Candidate::text).toList();
        Map<String, Object> body = Map.of(
                "model", "rerank-v3.5",
                "query", query,
                "documents", docs,
                "top_n", Math.min(topN, docs.size())
        );

        JsonNode res = cohereClient.post()
                .uri("/v2/rerank")
                .header("Authorization", "Bearer " + properties.cohereApiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        if (res == null || !res.has("results")) {
            return rerankLexical(query, candidates, topN);
        }

        List<RerankedCandidate> out = new ArrayList<>();
        for (JsonNode item : res.get("results")) {
            int idx = item.get("index").asInt();
            double score = item.get("relevance_score").asDouble();
            out.add(new RerankedCandidate(candidates.get(idx).chunkId(), score));
        }
        return out;
    }

    private List<RerankedCandidate> rerankLexical(String query, List<Candidate> candidates, int topN) {
        String lowerQuery = query.toLowerCase(Locale.ROOT);
        Set<String> queryTerms = Arrays.stream(lowerQuery.split("[^a-z0-9]+"))
                .filter(t -> t.length() > 2)
                .collect(java.util.stream.Collectors.toSet());

        return candidates.stream()
                .map(c -> {
                    String lowerText = c.text().toLowerCase(Locale.ROOT);
                    long matched = queryTerms.stream().filter(lowerText::contains).count();
                    double termCoverage = queryTerms.isEmpty() ? 0.0 : (double) matched / queryTerms.size();
                    double exactPhraseBonus = lowerText.contains(lowerQuery) ? 0.35 : 0.0;
                    double combined = (c.baseScore() * 0.4) + (termCoverage * 0.6) + exactPhraseBonus;
                    return new RerankedCandidate(c.chunkId(), combined);
                })
                .sorted(Comparator.comparingDouble(RerankedCandidate::rerankScore).reversed())
                .limit(topN)
                .toList();
    }
}
