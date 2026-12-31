package com.contractai.features.compliance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComplianceCheckRepository extends JpaRepository<ComplianceCheckEntity, UUID> {
    List<ComplianceCheckEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<ComplianceCheckEntity> findByIdAndUserId(UUID id, UUID userId);
}
