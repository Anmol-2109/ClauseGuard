package com.contractai.document.dto;

import com.contractai.document.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

public record DocumentVersionResponse(
        UUID id,
        int versionNumber,
        String originalFilename,
        String contentType,
        long fileSizeBytes,
        String checksumSha256,
        DocumentStatus status,
        String errorMessage,
        int pageCount,
        Instant createdAt,
        Instant updatedAt
) {}
