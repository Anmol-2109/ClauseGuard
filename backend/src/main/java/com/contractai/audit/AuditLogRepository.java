package com.contractai.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {
    List<AuditLogEntity> findTop50ByUserIdOrderByCreatedAtDesc(UUID userId);
    List<AuditLogEntity> findTop30ByOrderByCreatedAtDesc();
}
