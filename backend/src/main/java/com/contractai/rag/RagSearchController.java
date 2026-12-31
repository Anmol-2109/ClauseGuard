package com.contractai.rag;

import com.contractai.common.ApiResponse;
import com.contractai.rag.vector.VectorSearchFilter;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/rag")
@Tag(name = "RAG Retrieval", description = "Hybrid dense + BM25 + RRF + reranking retrieval")
public class RagSearchController {

    private final HybridRetrievalService retrievalService;

    public RagSearchController(HybridRetrievalService retrievalService) {
        this.retrievalService = retrievalService;
    }

    @PostMapping("/search")
    @Operation(summary = "Search user's indexed documents using Hybrid RAG")
    public ResponseEntity<ApiResponse<List<RetrievedEvidence>>> search(@RequestBody RagSearchRequest request) {
        VectorSearchFilter filter = new VectorSearchFilter(
                SecurityUtils.currentUserId(),
                request.documentId(),
                request.documentType(),
                request.jurisdiction(),
                request.clauseCategory()
        );
        HybridRetrievalService.RetrievalMode mode = request.mode() != null
                ? request.mode()
                : HybridRetrievalService.RetrievalMode.HYBRID_RRF_RERANK;
        int topK = request.topK() != null && request.topK() > 0 ? Math.min(request.topK(), 25) : 5;

        return ResponseEntity.ok(ApiResponse.ok(
                retrievalService.retrieve(request.query(), filter, topK, mode)));
    }

    public record RagSearchRequest(
            @NotBlank String query,
            UUID documentId,
            String documentType,
            String jurisdiction,
            String clauseCategory,
            Integer topK,
            HybridRetrievalService.RetrievalMode mode
    ) {}
}
