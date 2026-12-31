package com.contractai.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentVersionRepository extends JpaRepository<DocumentVersionEntity, UUID> {
    List<DocumentVersionEntity> findByDocumentIdOrderByVersionNumberDesc(UUID documentId);
    Optional<DocumentVersionEntity> findTopByDocumentIdOrderByVersionNumberDesc(UUID documentId);
    Optional<DocumentVersionEntity> findByDocumentIdAndChecksumSha256(UUID documentId, String checksumSha256);
    List<DocumentVersionEntity> findTop20ByStatusOrderByUpdatedAtDesc(DocumentStatus status);
}
