package com.contractai.features.analysis;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Contract Analysis & Risks", description = "Systematic contract review and deterministic risk scoring")
public class AnalysisController {

    private final AnalysisService analysisService;

    public AnalysisController(AnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping("/analysis/contract/{documentId}")
    @Operation(summary = "Run systematic contract analysis and risk detection on a document")
    public ResponseEntity<ApiResponse<AnalysisService.AnalysisDetailResponse>> analyze(
            @PathVariable UUID documentId,
            @RequestParam(value = "jurisdiction", required = false) String jurisdiction
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                analysisService.analyzeContract(SecurityUtils.currentUserId(), documentId, jurisdiction)));
    }

    @GetMapping("/analysis")
    @Operation(summary = "List user's contract analyses")
    public ResponseEntity<ApiResponse<List<AnalysisEntity>>> list() {
        return ResponseEntity.ok(ApiResponse.ok(
                analysisService.listAnalyses(SecurityUtils.currentUserId())));
    }

    @GetMapping("/analysis/{id}")
    @Operation(summary = "Get analysis details and risk findings")
    public ResponseEntity<ApiResponse<AnalysisService.AnalysisDetailResponse>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                analysisService.getAnalysis(SecurityUtils.currentUserId(), id)));
    }

    @GetMapping("/analysis/{id}/findings")
    @Operation(summary = "Get risk findings for an analysis")
    public ResponseEntity<ApiResponse<List<RiskFindingEntity>>> findings(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.ok(
                analysisService.getAnalysis(SecurityUtils.currentUserId(), id).riskFindings()));
    }

    @GetMapping("/risks")
    @Operation(summary = "Get top risk findings across all user contracts")
    public ResponseEntity<ApiResponse<List<RiskFindingEntity>>> allRisks() {
        return ResponseEntity.ok(ApiResponse.ok(
                analysisService.getAllUserRisks(SecurityUtils.currentUserId())));
    }
}
