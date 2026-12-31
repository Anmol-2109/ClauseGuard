package com.contractai.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DocumentEntity, UUID> {
    List<DocumentEntity> findByUserIdOrderByUpdatedAtDesc(UUID userId);
    List<DocumentEntity> findByUserIdAndDocumentTypeOrderByUpdatedAtDesc(UUID userId, DocumentType documentType);
    Optional<DocumentEntity> findByIdAndUserId(UUID id, UUID userId);
}
