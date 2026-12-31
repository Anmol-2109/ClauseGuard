package com.contractai.document.dto;

import java.util.List;

public record DocumentMetadataResponse(
        String agreementType,
        List<String> parties,
        String effectiveDate,
        String expirationDate,
        String governingJurisdiction,
        List<String> clauseCategories,
        String summaryNotes
) {}
