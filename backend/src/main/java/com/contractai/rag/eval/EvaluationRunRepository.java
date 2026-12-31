package com.contractai.rag.eval;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EvaluationRunRepository extends JpaRepository<EvaluationRunEntity, UUID> {
    List<EvaluationRunEntity> findTop20ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<EvaluationRunEntity> findTop20ByOrderByCreatedAtDesc();
}
