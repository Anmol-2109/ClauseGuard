package com.contractai.mcp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ToolInvocationRepository extends JpaRepository<ToolInvocationEntity, UUID> {
    List<ToolInvocationEntity> findTop50ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<ToolInvocationEntity> findByExecutionIdOrderByCreatedAtAsc(UUID executionId);
}
