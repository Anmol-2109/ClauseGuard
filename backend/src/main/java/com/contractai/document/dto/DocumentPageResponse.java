package com.contractai.document.dto;

public record DocumentPageResponse(
        int pageNumber,
        String heading,
        String content
) {}
