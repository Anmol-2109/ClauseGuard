package com.contractai.rag.eval;

import com.contractai.rag.HybridRetrievalService;
import com.contractai.rag.RetrievedEvidence;
import com.contractai.rag.vector.VectorSearchFilter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class RagEvaluationService {

    private final HybridRetrievalService retrievalService;
    private final EvaluationRunRepository evaluationRunRepository;

    public RagEvaluationService(
            HybridRetrievalService retrievalService,
            EvaluationRunRepository evaluationRunRepository
    ) {
        this.retrievalService = retrievalService;
        this.evaluationRunRepository = evaluationRunRepository;
    }

    public record BenchmarkCase(String query, Set<UUID> relevantChunkIds) {}

    public record ModeResult(
            HybridRetrievalService.RetrievalMode mode,
            int topK,
            int totalQueries,
            double recallAtK,
            double precisionAtK,
            double mrr,
            double ndcgAtK,
            double avgLatencyMs
    ) {}

    @Transactional
    public List<ModeResult> benchmarkAllModes(
            UUID userId,
            String datasetName,
            UUID documentId,
            List<BenchmarkCase> cases,
            int topK
    ) {
        List<ModeResult> results = new ArrayList<>();
        VectorSearchFilter filter = new VectorSearchFilter(userId, documentId, null, null, null);

        for (HybridRetrievalService.RetrievalMode mode : HybridRetrievalService.RetrievalMode.values()) {
            ModeResult r = evaluateMode(filter, cases, topK, mode);
            results.add(r);

            EvaluationRunEntity entity = new EvaluationRunEntity();
            entity.setUserId(userId);
            entity.setDatasetName(datasetName);
            entity.setRetrievalMode(mode.name());
            entity.setTopK(topK);
            entity.setRecallAtK(r.recallAtK());
            entity.setPrecisionAtK(r.precisionAtK());
            entity.setMrr(r.mrr());
            entity.setNdcgAtK(r.ndcgAtK());
            entity.setAvgLatencyMs(r.avgLatencyMs());
            evaluationRunRepository.save(entity);
        }
        return results;
    }

    private ModeResult evaluateMode(
            VectorSearchFilter filter,
            List<BenchmarkCase> cases,
            int topK,
            HybridRetrievalService.RetrievalMode mode
    ) {
        if (cases.isEmpty()) {
            return new ModeResult(mode, topK, 0, 0, 0, 0, 0, 0);
        }

        double totalRecall = 0.0;
        double totalPrecision = 0.0;
        double totalMrr = 0.0;
        double totalNdcg = 0.0;
        long totalNanos = 0L;

        for (BenchmarkCase c : cases) {
            long start = System.nanoTime();
            List<RetrievedEvidence> hits = retrievalService.retrieve(c.query(), filter, topK, mode);
            totalNanos += (System.nanoTime() - start);

            List<UUID> retrievedIds = hits.stream().map(RetrievedEvidence::chunkId).toList();
            long relevantFound = retrievedIds.stream().filter(c.relevantChunkIds()::contains).count();

            double recall = c.relevantChunkIds().isEmpty() ? 0.0 : (double) relevantFound / c.relevantChunkIds().size();
            double precision = retrievedIds.isEmpty() ? 0.0 : (double) relevantFound / retrievedIds.size();

            double rr = 0.0;
            double dcg = 0.0;
            for (int i = 0; i < retrievedIds.size(); i++) {
                if (c.relevantChunkIds().contains(retrievedIds.get(i))) {
                    if (rr == 0.0) rr = 1.0 / (i + 1);
                    dcg += 1.0 / (Math.log(i + 2) / Math.log(2));
                }
            }
            double idcg = 0.0;
            int idealCount = Math.min(topK, c.relevantChunkIds().size());
            for (int i = 0; i < idealCount; i++) {
                idcg += 1.0 / (Math.log(i + 2) / Math.log(2));
            }
            double ndcg = idcg == 0.0 ? 0.0 : dcg / idcg;

            totalRecall += recall;
            totalPrecision += precision;
            totalMrr += rr;
            totalNdcg += ndcg;
        }

        int n = cases.size();
        return new ModeResult(
                mode,
                topK,
                n,
                totalRecall / n,
                totalPrecision / n,
                totalMrr / n,
                totalNdcg / n,
                (totalNanos / 1_000_000.0) / n
        );
    }
}
