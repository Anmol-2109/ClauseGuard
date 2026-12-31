package com.contractai.features.compliance;

import com.contractai.agents.AgentResult;
import com.contractai.agents.SupervisorAgent;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentRepository;
import com.contractai.mcp.AgentRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ComplianceService {

    private final DocumentRepository documentRepository;
    private final ComplianceCheckRepository complianceRepository;
    private final SupervisorAgent supervisorAgent;
    private final ObjectMapper objectMapper;

    public ComplianceService(
            DocumentRepository documentRepository,
            ComplianceCheckRepository complianceRepository,
            SupervisorAgent supervisorAgent,
            ObjectMapper objectMapper
    ) {
        this.documentRepository = documentRepository;
        this.complianceRepository = complianceRepository;
        this.supervisorAgent = supervisorAgent;
        this.objectMapper = objectMapper;
    }

    public ComplianceCheckEntity runComplianceCheck(
            UUID userId,
            UUID documentId,
            String jurisdiction,
            List<String> requirements
    ) {
        documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));

        var orchestration = supervisorAgent.orchestrate(
                userId,
                documentId,
                null,
                "Check compliance against requirements",
                jurisdiction,
                requirements,
                SupervisorAgent.TaskType.COMPLIANCE_CHECK,
                null
        );

        AgentResult compRes = orchestration.agentResults().get(AgentRole.COMPLIANCE);
        Object matrix = compRes != null && compRes.findings() != null
                ? compRes.findings().get("complianceMatrix")
                : List.of();

        ComplianceCheckEntity entity = new ComplianceCheckEntity();
        entity.setUserId(userId);
        entity.setDocumentId(documentId);
        entity.setJurisdiction(jurisdiction);
        entity.setExecutionId(orchestration.executionId());
        entity.setMatrixJson(toJson(matrix));
        return complianceRepository.save(entity);
    }

    @Transactional(readOnly = true)
    public List<ComplianceCheckEntity> list(UUID userId) {
        return complianceRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public ComplianceCheckEntity get(UUID userId, UUID id) {
        return complianceRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Compliance check not found"));
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }
}
