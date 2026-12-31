package com.contractai.rag;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DocumentChunkRepository extends JpaRepository<DocumentChunkEntity, UUID> {
    List<DocumentChunkEntity> findByDocumentVersionIdOrderByChunkIndexAsc(UUID documentVersionId);
    List<DocumentChunkEntity> findByDocumentIdAndUserIdAndChunkLevelOrderByChunkIndexAsc(
            UUID documentId, UUID userId, String chunkLevel);
    void deleteByDocumentVersionId(UUID documentVersionId);
}
