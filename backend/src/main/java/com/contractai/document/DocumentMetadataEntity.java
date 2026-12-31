package com.contractai.document;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "document_metadata")
public class DocumentMetadataEntity {

    @Id
    @Column(name = "document_version_id")
    private UUID documentVersionId;

    @Column(name = "agreement_type", length = 100)
    private String agreementType;

    @Column(name = "parties_json", columnDefinition = "TEXT")
    private String partiesJson;

    @Column(name = "effective_date", length = 50)
    private String effectiveDate;

    @Column(name = "expiration_date", length = 50)
    private String expirationDate;

    @Column(name = "governing_jurisdiction", length = 150)
    private String governingJurisdiction;

    @Column(name = "clause_categories_json", columnDefinition = "TEXT")
    private String clauseCategoriesJson;

    @Column(name = "summary_notes", columnDefinition = "TEXT")
    private String summaryNotes;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void onSave() {
        updatedAt = Instant.now();
    }

    public UUID getDocumentVersionId() { return documentVersionId; }
    public void setDocumentVersionId(UUID documentVersionId) { this.documentVersionId = documentVersionId; }
    public String getAgreementType() { return agreementType; }
    public void setAgreementType(String agreementType) { this.agreementType = agreementType; }
    public String getPartiesJson() { return partiesJson; }
    public void setPartiesJson(String partiesJson) { this.partiesJson = partiesJson; }
    public String getEffectiveDate() { return effectiveDate; }
    public void setEffectiveDate(String effectiveDate) { this.effectiveDate = effectiveDate; }
    public String getExpirationDate() { return expirationDate; }
    public void setExpirationDate(String expirationDate) { this.expirationDate = expirationDate; }
    public String getGoverningJurisdiction() { return governingJurisdiction; }
    public void setGoverningJurisdiction(String governingJurisdiction) { this.governingJurisdiction = governingJurisdiction; }
    public String getClauseCategoriesJson() { return clauseCategoriesJson; }
    public void setClauseCategoriesJson(String clauseCategoriesJson) { this.clauseCategoriesJson = clauseCategoriesJson; }
    public String getSummaryNotes() { return summaryNotes; }
    public void setSummaryNotes(String summaryNotes) { this.summaryNotes = summaryNotes; }
    public Instant getUpdatedAt() { return updatedAt; }
}
