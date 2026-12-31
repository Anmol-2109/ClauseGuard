package com.contractai.document.parsing;

import java.util.List;

public record ParsedDocument(
        int pageCount,
        String fullText,
        List<ExtractedPage> pages
) {}
