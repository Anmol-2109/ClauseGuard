package com.contractai.features.analysis;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_findings")
public class RiskFindingEntity {

    @Id
    private UUID id;

    @Column(name = "analysis_id", nullable = false)
    private UUID analysisId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "risk_title", nullable = false, length = 255)
    private String riskTitle;

    @Column(name = "risk_category", nullable = false, length = 80)
    private String riskCategory;

    @Column(nullable = false)
    private int severity;

    @Column(nullable = false)
    private int likelihood;

    @Column(name = "risk_score", nullable = false)
    private int riskScore;

    @Column(name = "risk_band", nullable = false, length = 30)
    private String riskBand;

    @Column(name = "clause_id", length = 100)
    private String clauseId;

    @Column(name = "page_number")
    private Integer pageNumber;

    @Column(name = "citation_snippet", columnDefinition = "TEXT")
    private String citationSnippet;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "suggested_action", columnDefinition = "TEXT")
    private String suggestedAction;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getAnalysisId() { return analysisId; }
    public void setAnalysisId(UUID analysisId) { this.analysisId = analysisId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getRiskTitle() { return riskTitle; }
    public void setRiskTitle(String riskTitle) { this.riskTitle = riskTitle; }
    public String getRiskCategory() { return riskCategory; }
    public void setRiskCategory(String riskCategory) { this.riskCategory = riskCategory; }
    public int getSeverity() { return severity; }
    public void setSeverity(int severity) { this.severity = severity; }
    public int getLikelihood() { return likelihood; }
    public void setLikelihood(int likelihood) { this.likelihood = likelihood; }
    public int getRiskScore() { return riskScore; }
    public void setRiskScore(int riskScore) { this.riskScore = riskScore; }
    public String getRiskBand() { return riskBand; }
    public void setRiskBand(String riskBand) { this.riskBand = riskBand; }
    public String getClauseId() { return clauseId; }
    public void setClauseId(String clauseId) { this.clauseId = clauseId; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }
    public String getCitationSnippet() { return citationSnippet; }
    public void setCitationSnippet(String citationSnippet) { this.citationSnippet = citationSnippet; }
    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }
    public String getSuggestedAction() { return suggestedAction; }
    public void setSuggestedAction(String suggestedAction) { this.suggestedAction = suggestedAction; }
    public Instant getCreatedAt() { return createdAt; }
}
