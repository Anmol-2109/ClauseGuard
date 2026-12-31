package com.contractai.features.amendments;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "suggested_amendments")
public class SuggestedAmendmentEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "original_clause", nullable = false, columnDefinition = "TEXT")
    private String originalClause;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String concern;

    @Column(name = "suggested_wording", nullable = false, columnDefinition = "TEXT")
    private String suggestedWording;

    @Column(name = "obligation_change", columnDefinition = "TEXT")
    private String obligationChange;

    @Column(columnDefinition = "TEXT")
    private String assumptions;

    @Column(name = "approval_status", nullable = false, length = 30)
    private String approvalStatus = "PENDING";

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getDocumentId() { return documentId; }
    public void setDocumentId(UUID documentId) { this.documentId = documentId; }
    public String getOriginalClause() { return originalClause; }
    public void setOriginalClause(String originalClause) { this.originalClause = originalClause; }
    public String getConcern() { return concern; }
    public void setConcern(String concern) { this.concern = concern; }
    public String getSuggestedWording() { return suggestedWording; }
    public void setSuggestedWording(String suggestedWording) { this.suggestedWording = suggestedWording; }
    public String getObligationChange() { return obligationChange; }
    public void setObligationChange(String obligationChange) { this.obligationChange = obligationChange; }
    public String getAssumptions() { return assumptions; }
    public void setAssumptions(String assumptions) { this.assumptions = assumptions; }
    public String getApprovalStatus() { return approvalStatus; }
    public void setApprovalStatus(String approvalStatus) { this.approvalStatus = approvalStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
