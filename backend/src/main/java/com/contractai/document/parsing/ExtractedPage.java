package com.contractai.document.parsing;

public record ExtractedPage(
        int pageNumber,
        String heading,
        String content
) {}
