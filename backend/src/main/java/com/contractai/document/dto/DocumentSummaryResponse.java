package com.contractai.document.dto;

import com.contractai.document.DocumentStatus;
import com.contractai.document.DocumentType;

import java.time.Instant;
import java.util.UUID;

public record DocumentSummaryResponse(
        UUID id,
        String title,
        DocumentType documentType,
        boolean searchable,
        UUID currentVersionId,
        int latestVersionNumber,
        DocumentStatus status,
        int pageCount,
        String agreementType,
        Instant createdAt,
        Instant updatedAt
) {}
