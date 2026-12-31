package com.contractai.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface DocumentPageRepository extends JpaRepository<DocumentPageEntity, UUID> {
    List<DocumentPageEntity> findByDocumentVersionIdOrderByPageNumberAsc(UUID documentVersionId);
    void deleteByDocumentVersionId(UUID documentVersionId);
}
