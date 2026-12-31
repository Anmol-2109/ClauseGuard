package com.contractai.features.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnalysisRepository extends JpaRepository<AnalysisEntity, UUID> {
    List<AnalysisEntity> findByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<AnalysisEntity> findByIdAndUserId(UUID id, UUID userId);
}
