package com.contractai.document.dto;

import com.contractai.document.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

public record DocumentStatusResponse(
        UUID documentId,
        UUID versionId,
        int versionNumber,
        DocumentStatus status,
        boolean searchable,
        int pageCount,
        String errorMessage,
        Instant updatedAt
) {}
