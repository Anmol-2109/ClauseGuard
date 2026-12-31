package com.contractai.document.dto;

import com.contractai.document.DocumentType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DocumentDetailResponse(
        UUID id,
        String title,
        DocumentType documentType,
        boolean searchable,
        DocumentVersionResponse currentVersion,
        DocumentMetadataResponse metadata,
        List<DocumentPageResponse> pages,
        Instant createdAt,
        Instant updatedAt
) {}
