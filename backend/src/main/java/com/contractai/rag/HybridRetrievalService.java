package com.contractai.rag;

import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentRepository;
import com.contractai.observability.AiMetricsService;
import com.contractai.rag.rerank.RerankerService;
import com.contractai.rag.sparse.LuceneBm25IndexService;
import com.contractai.rag.vector.VectorHit;
import com.contractai.rag.vector.VectorIndexPort;
import com.contractai.rag.vector.VectorSearchFilter;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class HybridRetrievalService {

    public enum RetrievalMode {
        DENSE_ONLY,
        BM25_ONLY,
        HYBRID_RRF,
        HYBRID_RRF_RERANK
    }

    private final EmbeddingModel embeddingModel;
    private final VectorIndexPort vectorIndex;
    private final LuceneBm25IndexService bm25Index;
    private final RerankerService rerankerService;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentRepository documentRepository;
    private final RagProperties properties;
    private final AiMetricsService metricsService;

    public HybridRetrievalService(
            EmbeddingModel embeddingModel,
            VectorIndexPort vectorIndex,
            LuceneBm25IndexService bm25Index,
            RerankerService rerankerService,
            DocumentChunkRepository chunkRepository,
            DocumentRepository documentRepository,
            RagProperties properties,
            AiMetricsService metricsService
    ) {
        this.embeddingModel = embeddingModel;
        this.vectorIndex = vectorIndex;
        this.bm25Index = bm25Index;
        this.rerankerService = rerankerService;
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
        this.properties = properties;
        this.metricsService = metricsService;
    }

    public List<RetrievedEvidence> retrieve(
            String query,
            VectorSearchFilter filter,
            int topK,
            RetrievalMode mode
    ) {
        long startNanos = System.nanoTime();
        int candidateLimit = Math.max(topK * 3, 15);

        List<VectorHit> denseHits = (mode == RetrievalMode.BM25_ONLY)
                ? List.of()
                : vectorIndex.search(embeddingModel.embed(query), filter, candidateLimit);

        List<VectorHit> sparseHits = (mode == RetrievalMode.DENSE_ONLY)
                ? List.of()
                : bm25Index.search(query, filter, candidateLimit);

        Map<UUID, ScoreAccumulator> merged = new LinkedHashMap<>();
        int rrfK = properties.rrfK() > 0 ? properties.rrfK() : 60;
        double wDense = properties.denseWeight() > 0 ? properties.denseWeight() : 0.55;
        double wSparse = properties.sparseWeight() > 0 ? properties.sparseWeight() : 0.45;

        for (int i = 0; i < denseHits.size(); i++) {
            VectorHit hit = denseHits.get(i);
            ScoreAccumulator acc = merged.computeIfAbsent(hit.chunkId(), id -> new ScoreAccumulator());
            acc.denseScore = hit.score();
            acc.rrfScore += (mode == RetrievalMode.DENSE_ONLY ? hit.score() : wDense / (rrfK + i + 1));
        }

        for (int i = 0; i < sparseHits.size(); i++) {
            VectorHit hit = sparseHits.get(i);
            ScoreAccumulator acc = merged.computeIfAbsent(hit.chunkId(), id -> new ScoreAccumulator());
            acc.bm25Score = hit.score();
            acc.rrfScore += (mode == RetrievalMode.BM25_ONLY ? hit.score() : wSparse / (rrfK + i + 1));
        }

        if (merged.isEmpty()) return List.of();

        List<UUID> candidateIds = merged.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue().rrfScore, a.getValue().rrfScore))
                .limit(candidateLimit)
                .map(Map.Entry::getKey)
                .toList();

        Map<UUID, DocumentChunkEntity> chunkMap = chunkRepository.findAllById(candidateIds).stream()
                .collect(Collectors.toMap(DocumentChunkEntity::getId, Function.identity()));

        List<UUID> orderedIds;
        Map<UUID, Double> finalScores = new HashMap<>();

        if (mode == RetrievalMode.HYBRID_RRF_RERANK) {
            List<RerankerService.Candidate> rerankInputs = candidateIds.stream()
                    .filter(chunkMap::containsKey)
                    .map(id -> new RerankerService.Candidate(id, chunkMap.get(id).getContent(), merged.get(id).rrfScore))
                    .toList();
            var reranked = rerankerService.rerank(query, rerankInputs, topK);
            orderedIds = reranked.stream().map(RerankerService.RerankedCandidate::chunkId).toList();
            reranked.forEach(r -> finalScores.put(r.chunkId(), r.rerankScore()));
        } else {
            orderedIds = candidateIds.stream().limit(topK).toList();
            orderedIds.forEach(id -> finalScores.put(id, merged.get(id).rrfScore));
        }

        // Fetch parent chunks for full legal context
        Set<UUID> parentIds = orderedIds.stream()
                .map(chunkMap::get)
                .filter(Objects::nonNull)
                .map(DocumentChunkEntity::getParentChunkId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, DocumentChunkEntity> parentMap = parentIds.isEmpty()
                ? Map.of()
                : chunkRepository.findAllById(parentIds).stream()
                        .collect(Collectors.toMap(DocumentChunkEntity::getId, Function.identity()));

        Set<UUID> docIds = orderedIds.stream()
                .map(chunkMap::get)
                .filter(Objects::nonNull)
                .map(DocumentChunkEntity::getDocumentId)
                .collect(Collectors.toSet());

        Map<UUID, String> docTitles = documentRepository.findAllById(docIds).stream()
                .collect(Collectors.toMap(DocumentEntity::getId, DocumentEntity::getTitle));

        List<RetrievedEvidence> results = new ArrayList<>();
        for (UUID id : orderedIds) {
            DocumentChunkEntity chunk = chunkMap.get(id);
            if (chunk == null) continue;
            DocumentChunkEntity parent = chunk.getParentChunkId() != null ? parentMap.get(chunk.getParentChunkId()) : null;
            ScoreAccumulator acc = merged.get(id);

            results.add(new RetrievedEvidence(
                    chunk.getId(),
                    chunk.getParentChunkId(),
                    chunk.getDocumentId(),
                    docTitles.getOrDefault(chunk.getDocumentId(), "Document"),
                    chunk.getDocumentVersionId(),
                    chunk.getPageNumber(),
                    chunk.getClauseId(),
                    chunk.getClauseCategory(),
                    chunk.getHeading(),
                    chunk.getContent(),
                    parent != null ? parent.getContent() : chunk.getContent(),
                    acc.denseScore,
                    acc.bm25Score,
                    acc.rrfScore,
                    finalScores.getOrDefault(id, acc.rrfScore)
            ));
        }
        metricsService.recordRagRetrieval(mode.name(), (System.nanoTime() - startNanos) / 1_000_000L);
        return results;
    }

    private static class ScoreAccumulator {
        double denseScore = 0.0;
        double bm25Score = 0.0;
        double rrfScore = 0.0;
    }
}
