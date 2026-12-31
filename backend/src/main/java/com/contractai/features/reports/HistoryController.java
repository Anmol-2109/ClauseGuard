package com.contractai.features.reports;

import com.contractai.audit.AuditLogRepository;
import com.contractai.common.ApiResponse;
import com.contractai.features.analysis.AnalysisRepository;
import com.contractai.features.compliance.ComplianceCheckRepository;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/history")
@Tag(name = "History", description = "Unified user activity, analyses, compliance checks, and reports")
public class HistoryController {

    private final AnalysisRepository analysisRepository;
    private final ComplianceCheckRepository complianceRepository;
    private final GeneratedReportRepository reportRepository;
    private final AuditLogRepository auditLogRepository;

    public HistoryController(
            AnalysisRepository analysisRepository,
            ComplianceCheckRepository complianceRepository,
            GeneratedReportRepository reportRepository,
            AuditLogRepository auditLogRepository
    ) {
        this.analysisRepository = analysisRepository;
        this.complianceRepository = complianceRepository;
        this.reportRepository = reportRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @GetMapping
    @Operation(summary = "Get user's unified document, analysis, compliance, and report history")
    public ResponseEntity<ApiResponse<Map<String, Object>>> history() {
        UUID userId = SecurityUtils.currentUserId();
        return ResponseEntity.ok(ApiResponse.ok(Map.of(
                "analyses", analysisRepository.findByUserIdOrderByCreatedAtDesc(userId),
                "complianceChecks", complianceRepository.findByUserIdOrderByCreatedAtDesc(userId),
                "reports", reportRepository.findByUserIdOrderByCreatedAtDesc(userId),
                "auditLogs", auditLogRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId)
        )));
    }
}
