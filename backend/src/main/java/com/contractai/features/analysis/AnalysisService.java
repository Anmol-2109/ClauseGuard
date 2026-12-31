package com.contractai.features.analysis;

import com.contractai.agents.AgentResult;
import com.contractai.agents.SupervisorAgent;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentRepository;
import com.contractai.mcp.AgentRole;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AnalysisService {

    private final DocumentRepository documentRepository;
    private final AnalysisRepository analysisRepository;
    private final RiskFindingRepository riskFindingRepository;
    private final SupervisorAgent supervisorAgent;
    private final ObjectMapper objectMapper;

    public AnalysisService(
            DocumentRepository documentRepository,
            AnalysisRepository analysisRepository,
            RiskFindingRepository riskFindingRepository,
            SupervisorAgent supervisorAgent,
            ObjectMapper objectMapper
    ) {
        this.documentRepository = documentRepository;
        this.analysisRepository = analysisRepository;
        this.riskFindingRepository = riskFindingRepository;
        this.supervisorAgent = supervisorAgent;
        this.objectMapper = objectMapper;
    }

    public record AnalysisDetailResponse(
            AnalysisEntity analysis,
            List<RiskFindingEntity> riskFindings
    ) {}

    public AnalysisDetailResponse analyzeContract(UUID userId, UUID documentId, String jurisdiction) {
        DocumentEntity doc = documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));

        var orchestration = supervisorAgent.orchestrate(
                userId,
                documentId,
                null,
                "Analyze contract clauses, key obligations, and risks for " + doc.getTitle(),
                jurisdiction,
                null,
                SupervisorAgent.TaskType.CONTRACT_ANALYSIS,
                null
        );

        AnalysisEntity analysis = new AnalysisEntity();
        analysis.setUserId(userId);
        analysis.setDocumentId(documentId);
        analysis.setDocumentVersionId(doc.getCurrentVersionId());
        analysis.setExecutionId(orchestration.executionId());
        analysis.setAnalysisType("CONTRACT_ANALYSIS");
        analysis.setExecutiveSummary(orchestration.summary());
        analysis.setResultJson(toJson(orchestration));
        analysis = analysisRepository.save(analysis);

        List<RiskFindingEntity> savedRisks = persistRisks(analysis.getId(), userId, orchestration.agentResults());
        return new AnalysisDetailResponse(analysis, savedRisks);
    }

    @Transactional(readOnly = true)
    public List<AnalysisEntity> listAnalyses(UUID userId) {
        return analysisRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public AnalysisDetailResponse getAnalysis(UUID userId, UUID analysisId) {
        AnalysisEntity analysis = analysisRepository.findByIdAndUserId(analysisId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Analysis not found"));
        List<RiskFindingEntity> risks = riskFindingRepository.findByAnalysisIdOrderByRiskScoreDesc(analysisId);
        return new AnalysisDetailResponse(analysis, risks);
    }

    @Transactional(readOnly = true)
    public List<RiskFindingEntity> getAllUserRisks(UUID userId) {
        return riskFindingRepository.findTop50ByUserIdOrderByRiskScoreDescCreatedAtDesc(userId);
    }

    @SuppressWarnings("unchecked")
    private List<RiskFindingEntity> persistRisks(
            UUID analysisId,
            UUID userId,
            Map<AgentRole, AgentResult> agentResults
    ) {
        AgentResult riskRes = agentResults.get(AgentRole.RISK);
        if (riskRes == null || riskRes.findings() == null) return List.of();

        Object rawFindings = riskRes.findings().get("riskFindings");
        if (!(rawFindings instanceof List<?> list)) return List.of();

        List<RiskFindingEntity> entities = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) continue;
            Map<String, Object> scoreMap = map.get("score") instanceof Map<?, ?> sm
                    ? (Map<String, Object>) sm
                    : Map.of("severity", 3, "likelihood", 3, "score", 9, "band", "MEDIUM");

            String category = str(map.get("category"), "GENERAL");
            RiskFindingEntity rf = new RiskFindingEntity();
            rf.setAnalysisId(analysisId);
            rf.setUserId(userId);
            rf.setRiskTitle("Potential " + category.replace('_', ' ') + " Risk");
            rf.setRiskCategory(category);
            rf.setSeverity(intVal(scoreMap.get("severity"), 3));
            rf.setLikelihood(intVal(scoreMap.get("likelihood"), 3));
            rf.setRiskScore(intVal(scoreMap.get("score"), 9));
            rf.setRiskBand(str(scoreMap.get("band"), "MEDIUM"));
            rf.setClauseId(str(map.get("clauseId"), "N/A"));
            rf.setPageNumber(intVal(map.get("pageNumber"), 1));
            rf.setCitationSnippet(str(map.get("excerpt"), ""));
            rf.setExplanation("Flagged by deterministic risk pattern inspection in clause " + rf.getClauseId());
            rf.setSuggestedAction("Review clause terms and consider requesting balanced mutual protections.");
            entities.add(rf);
        }
        return riskFindingRepository.saveAll(entities);
    }

    private String str(Object v, String fallback) {
        return v != null ? v.toString() : fallback;
    }

    private int intVal(Object v, int fallback) {
        if (v instanceof Number n) return n.intValue();
        try {
            return v != null ? Integer.parseInt(v.toString()) : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }
}
