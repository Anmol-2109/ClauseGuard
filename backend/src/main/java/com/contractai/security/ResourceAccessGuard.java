package com.contractai.security;

import com.contractai.document.DocumentRepository;
import com.contractai.features.analysis.AnalysisRepository;
import com.contractai.features.chat.ConversationRepository;
import com.contractai.features.compliance.ComplianceCheckRepository;
import com.contractai.features.reports.GeneratedReportRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Resource-level authorization helper for method security and service-layer ownership checks.
 */
@Component("resourceGuard")
public class ResourceAccessGuard {

    private final DocumentRepository documentRepository;
    private final ConversationRepository conversationRepository;
    private final AnalysisRepository analysisRepository;
    private final ComplianceCheckRepository complianceRepository;
    private final GeneratedReportRepository reportRepository;

    public ResourceAccessGuard(
            DocumentRepository documentRepository,
            ConversationRepository conversationRepository,
            AnalysisRepository analysisRepository,
            ComplianceCheckRepository complianceRepository,
            GeneratedReportRepository reportRepository
    ) {
        this.documentRepository = documentRepository;
        this.conversationRepository = conversationRepository;
        this.analysisRepository = analysisRepository;
        this.complianceRepository = complianceRepository;
        this.reportRepository = reportRepository;
    }

    public boolean ownsDocument(UUID documentId) {
        return documentId != null && documentRepository.findByIdAndUserId(documentId, SecurityUtils.currentUserId()).isPresent();
    }

    public boolean ownsConversation(UUID conversationId) {
        return conversationId != null && conversationRepository.findByIdAndUserId(conversationId, SecurityUtils.currentUserId()).isPresent();
    }

    public boolean ownsAnalysis(UUID analysisId) {
        return analysisId != null && analysisRepository.findByIdAndUserId(analysisId, SecurityUtils.currentUserId()).isPresent();
    }

    public boolean ownsCompliance(UUID complianceId) {
        return complianceId != null && complianceRepository.findByIdAndUserId(complianceId, SecurityUtils.currentUserId()).isPresent();
    }

    public boolean ownsReport(UUID reportId) {
        return reportId != null && reportRepository.findByIdAndUserId(reportId, SecurityUtils.currentUserId()).isPresent();
    }
}
