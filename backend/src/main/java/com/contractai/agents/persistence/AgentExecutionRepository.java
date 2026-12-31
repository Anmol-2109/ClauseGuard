package com.contractai.agents.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentExecutionRepository extends JpaRepository<AgentExecutionEntity, UUID> {
    List<AgentExecutionEntity> findTop30ByUserIdOrderByCreatedAtDesc(UUID userId);
    Optional<AgentExecutionEntity> findByIdAndUserId(UUID id, UUID userId);
    List<AgentExecutionEntity> findTop20ByOrderByCreatedAtDesc();
}
