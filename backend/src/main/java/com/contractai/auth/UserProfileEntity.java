package com.contractai.auth;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_profiles")
public class UserProfileEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "default_jurisdiction", length = 100)
    private String defaultJurisdiction;

    @Column(name = "preferred_language", nullable = false, length = 20)
    private String preferredLanguage = "en";

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    void onSave() {
        updatedAt = Instant.now();
    }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getDefaultJurisdiction() { return defaultJurisdiction; }
    public void setDefaultJurisdiction(String defaultJurisdiction) { this.defaultJurisdiction = defaultJurisdiction; }
    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
    public Instant getUpdatedAt() { return updatedAt; }
}
