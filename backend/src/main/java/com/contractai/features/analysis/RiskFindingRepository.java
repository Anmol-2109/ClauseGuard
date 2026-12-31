package com.contractai.features.analysis;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RiskFindingRepository extends JpaRepository<RiskFindingEntity, UUID> {
    List<RiskFindingEntity> findByAnalysisIdOrderByRiskScoreDesc(UUID analysisId);
    List<RiskFindingEntity> findTop50ByUserIdOrderByRiskScoreDescCreatedAtDesc(UUID userId);
}
