package com.contractai.features.amendments;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SuggestedAmendmentRepository extends JpaRepository<SuggestedAmendmentEntity, UUID> {
    List<SuggestedAmendmentEntity> findByUserIdAndDocumentIdOrderByCreatedAtDesc(UUID userId, UUID documentId);
    List<SuggestedAmendmentEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<SuggestedAmendmentEntity> findByIdAndUserId(UUID id, UUID userId);
}
