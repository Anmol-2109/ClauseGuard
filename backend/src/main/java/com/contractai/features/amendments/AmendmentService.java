package com.contractai.features.amendments;

import com.contractai.agents.AgentTaskRequest;
import com.contractai.agents.specialists.DraftingAgent;
import com.contractai.audit.AuditService;
import com.contractai.common.BadRequestException;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AmendmentService {

    private final DocumentRepository documentRepository;
    private final SuggestedAmendmentRepository amendmentRepository;
    private final DraftingAgent draftingAgent;
    private final AuditService auditService;

    public AmendmentService(
            DocumentRepository documentRepository,
            SuggestedAmendmentRepository amendmentRepository,
            DraftingAgent draftingAgent,
            AuditService auditService
    ) {
        this.documentRepository = documentRepository;
        this.amendmentRepository = amendmentRepository;
        this.draftingAgent = draftingAgent;
        this.auditService = auditService;
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public SuggestedAmendmentEntity suggest(UUID userId, UUID documentId, String concern, String originalClause) {
        documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));

        var result = draftingAgent.execute(new AgentTaskRequest(
                UUID.randomUUID(), null, userId, documentId, null,
                concern, null, null, Map.of()
        ));

        String excerpt = originalClause != null && !originalClause.isBlank() ? originalClause : "";
        String wording = "Clarify mutual notice obligations and cap liability to direct damages.";
        String assumptions = "Requires explicit user approval and legal review before execution.";

        if (result.findings().get("proposedAmendments") instanceof List<?> list && !list.isEmpty()
                && list.get(0) instanceof Map<?, ?> m) {
            if (excerpt.isBlank() && m.get("originalExcerpt") != null) {
                excerpt = m.get("originalExcerpt").toString();
            }
            if (m.get("suggestedWording") != null) {
                wording = m.get("suggestedWording").toString();
            }
            if (m.get("assumptions") != null) {
                assumptions = m.get("assumptions").toString();
            }
        }

        SuggestedAmendmentEntity entity = new SuggestedAmendmentEntity();
        entity.setUserId(userId);
        entity.setDocumentId(documentId);
        entity.setOriginalClause(excerpt.isBlank() ? "Clause matched for: " + concern : excerpt);
        entity.setConcern(concern);
        entity.setSuggestedWording(wording);
        entity.setObligationChange("Balances obligations and reduces unilateral risk exposure.");
        entity.setAssumptions(assumptions);
        entity.setApprovalStatus("PENDING");
        return amendmentRepository.save(entity);
    }

    @Transactional(readOnly = true)
    public List<SuggestedAmendmentEntity> list(UUID userId, UUID documentId) {
        return documentId != null
                ? amendmentRepository.findByUserIdAndDocumentIdOrderByCreatedAtDesc(userId, documentId)
                : amendmentRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public SuggestedAmendmentEntity review(UUID userId, UUID amendmentId, String suggestedWording, String approvalStatus) {
        SuggestedAmendmentEntity entity = amendmentRepository.findByIdAndUserId(amendmentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Amendment not found"));

        if (suggestedWording != null && !suggestedWording.isBlank()) {
            entity.setSuggestedWording(suggestedWording.trim());
        }
        if (approvalStatus != null) {
            String upper = approvalStatus.trim().toUpperCase();
            if (!List.of("PENDING", "APPROVED", "REJECTED").contains(upper)) {
                throw new BadRequestException("Invalid approvalStatus; must be PENDING, APPROVED, or REJECTED");
            }
            entity.setApprovalStatus(upper);
            auditService.record(userId, "AMENDMENT_" + upper, "AMENDMENT", amendmentId.toString(), null);
        }
        return amendmentRepository.save(entity);
    }
}
