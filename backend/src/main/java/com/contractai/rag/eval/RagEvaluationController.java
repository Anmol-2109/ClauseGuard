package com.contractai.rag.eval;

import com.contractai.common.ApiResponse;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.DocumentChunkRepository;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/rag")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "RAG Evaluation", description = "Reproducible 4-mode retrieval benchmarking (Admin only)")
public class RagEvaluationController {

    private final RagEvaluationService evaluationService;
    private final EvaluationRunRepository repository;
    private final DocumentChunkRepository chunkRepository;

    public RagEvaluationController(
            RagEvaluationService evaluationService,
            EvaluationRunRepository repository,
            DocumentChunkRepository chunkRepository
    ) {
        this.evaluationService = evaluationService;
        this.repository = repository;
        this.chunkRepository = chunkRepository;
    }

    @PostMapping("/evaluate/cuad-sample")
    @Operation(summary = "Run an automated 4-mode CUAD-style benchmark against an indexed document")
    public ResponseEntity<ApiResponse<List<RagEvaluationService.ModeResult>>> evaluateCuadSample(
            @RequestParam UUID documentId
    ) {
        UUID userId = SecurityUtils.currentUserId();
        List<DocumentChunkEntity> children = chunkRepository
                .findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(documentId, userId, "CHILD");
        List<RagEvaluationService.BenchmarkCase> cases = new ArrayList<>();
        for (DocumentChunkEntity c : children) {
            if ("TERMINATION".equals(c.getClauseCategory())) {
                cases.add(new RagEvaluationService.BenchmarkCase("What are the termination notice conditions?", Set.of(c.getId())));
            } else if ("LIABILITY".equals(c.getClauseCategory())) {
                cases.add(new RagEvaluationService.BenchmarkCase("Is there a limitation of liability cap?", Set.of(c.getId())));
            } else if ("CONFIDENTIALITY".equals(c.getClauseCategory())) {
                cases.add(new RagEvaluationService.BenchmarkCase("What are the confidentiality obligations?", Set.of(c.getId())));
            }
        }
        return ResponseEntity.ok(ApiResponse.ok(
                evaluationService.benchmarkAllModes(userId, "cuad-auto-sample", documentId, cases, 5)));
    }

    @PostMapping("/evaluate")
    @Operation(summary = "Run 4-mode retrieval benchmark (Dense, BM25, Hybrid RRF, Hybrid RRF + Rerank)")
    public ResponseEntity<ApiResponse<List<RagEvaluationService.ModeResult>>> evaluate(
            @RequestBody EvaluateRequest request
    ) {
        List<RagEvaluationService.BenchmarkCase> cases = request.cases().stream()
                .map(c -> new RagEvaluationService.BenchmarkCase(c.query(), c.relevantChunkIds()))
                .toList();
        int topK = request.topK() != null && request.topK() > 0 ? request.topK() : 5;
        return ResponseEntity.ok(ApiResponse.ok(evaluationService.benchmarkAllModes(
                SecurityUtils.currentUserId(),
                request.datasetName(),
                request.documentId(),
                cases,
                topK
        )));
    }

    @GetMapping("/evaluations")
    @Operation(summary = "List recent RAG evaluation runs for the current user")
    public ResponseEntity<ApiResponse<List<EvaluationRunEntity>>> listRuns() {
        return ResponseEntity.ok(ApiResponse.ok(
                repository.findTop20ByUserIdOrderByCreatedAtDesc(SecurityUtils.currentUserId())));
    }

    public record EvaluateCaseDto(String query, Set<UUID> relevantChunkIds) {}
    public record EvaluateRequest(String datasetName, UUID documentId, Integer topK, List<EvaluateCaseDto> cases) {}
}
