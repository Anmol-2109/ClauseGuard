package com.contractai.rag.chunking;

import com.contractai.document.DocumentPageEntity;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.RagProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Structure-aware legal chunker producing Parent (section/clause) and Child (overlapping) chunks.
 */
@Service
public class LegalChunkerService {

    private static final Pattern CLAUSE_HEADER = Pattern.compile(
            "(?m)^(?:(?:SECTION|ARTICLE|CLAUSE)\\s+[0-9IVX]+(?:\\.[0-9]+)*\\.?|\\d+(?:\\.\\d+)*\\.?)\\s+([A-Z][A-Za-z0-9\\s,&'-]{2,80})"
    );

    private final RagProperties properties;

    public LegalChunkerService(RagProperties properties) {
        this.properties = properties;
    }

    public List<DocumentChunkEntity> chunkPages(
            UUID userId,
            UUID documentId,
            UUID versionId,
            List<DocumentPageEntity> pages,
            String embeddingModel,
            String embeddingVersion
    ) {
        int parentMax = properties.parentChunkMaxChars() > 0 ? properties.parentChunkMaxChars() : 1600;
        int childMax = properties.childChunkMaxChars() > 0 ? properties.childChunkMaxChars() : 550;
        int overlap = Math.max(0, properties.childChunkOverlapChars());

        List<DocumentChunkEntity> result = new ArrayList<>();
        int globalIndex = 0;

        for (DocumentPageEntity page : pages) {
            List<SectionBlock> sections = splitIntoSections(page.getContent(), page.getHeading());
            for (SectionBlock sec : sections) {
                List<String> parentTexts = splitTextCleanly(sec.text(), parentMax, 0);
                for (String parentText : parentTexts) {
                    DocumentChunkEntity parent = new DocumentChunkEntity();
                    parent.setId(UUID.randomUUID());
                    parent.setUserId(userId);
                    parent.setDocumentId(documentId);
                    parent.setDocumentVersionId(versionId);
                    parent.setChunkLevel("PARENT");
                    parent.setChunkIndex(globalIndex++);
                    parent.setPageNumber(page.getPageNumber());
                    parent.setClauseId(sec.clauseId());
                    parent.setClauseCategory(inferClauseCategory(parentText));
                    parent.setHeading(sec.heading());
                    parent.setContent(parentText);
                    parent.setTokenEstimate(estimateTokens(parentText));
                    parent.setEmbeddingModel(embeddingModel);
                    parent.setEmbeddingVersion(embeddingVersion);
                    result.add(parent);

                    List<String> childTexts = splitTextCleanly(parentText, childMax, overlap);
                    for (String childText : childTexts) {
                        DocumentChunkEntity child = new DocumentChunkEntity();
                        child.setId(UUID.randomUUID());
                        child.setUserId(userId);
                        child.setDocumentId(documentId);
                        child.setDocumentVersionId(versionId);
                        child.setParentChunkId(parent.getId());
                        child.setChunkLevel("CHILD");
                        child.setChunkIndex(globalIndex++);
                        child.setPageNumber(page.getPageNumber());
                        child.setClauseId(sec.clauseId());
                        child.setClauseCategory(parent.getClauseCategory());
                        child.setHeading(sec.heading());
                        child.setContent(childText);
                        child.setTokenEstimate(estimateTokens(childText));
                        child.setEmbeddingModel(embeddingModel);
                        child.setEmbeddingVersion(embeddingVersion);
                        result.add(child);
                    }
                }
            }
        }
        return result;
    }

    private List<SectionBlock> splitIntoSections(String content, String fallbackHeading) {
        if (content == null || content.isBlank()) return List.of();
        Matcher m = CLAUSE_HEADER.matcher(content);
        List<Integer> starts = new ArrayList<>();
        List<String> headers = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
            headers.add(m.group(0).trim());
        }

        if (starts.isEmpty()) {
            return List.of(new SectionBlock(null, fallbackHeading, content.trim()));
        }

        List<SectionBlock> blocks = new ArrayList<>();
        if (starts.get(0) > 0) {
            String preamble = content.substring(0, starts.get(0)).trim();
            if (!preamble.isEmpty()) {
                blocks.add(new SectionBlock(null, fallbackHeading, preamble));
            }
        }
        for (int i = 0; i < starts.size(); i++) {
            int start = starts.get(i);
            int end = (i + 1 < starts.size()) ? starts.get(i + 1) : content.length();
            String slice = content.substring(start, end).trim();
            String header = headers.get(i);
            String clauseId = extractClauseId(header);
            blocks.add(new SectionBlock(clauseId, header, slice));
        }
        return blocks;
    }

    private String extractClauseId(String header) {
        String[] parts = header.split("\\s+", 3);
        if (parts.length >= 2 && (parts[0].equalsIgnoreCase("SECTION")
                || parts[0].equalsIgnoreCase("ARTICLE")
                || parts[0].equalsIgnoreCase("CLAUSE"))) {
            return (parts[0] + " " + parts[1]).replaceAll("\\.$", "");
        }
        return parts[0].replaceAll("\\.$", "");
    }

    private List<String> splitTextCleanly(String text, int maxChars, int overlap) {
        String trimmed = text.trim();
        if (trimmed.length() <= maxChars) {
            return List.of(trimmed);
        }
        List<String> chunks = new ArrayList<>();
        int start = 0;
        while (start < trimmed.length()) {
            int end = Math.min(start + maxChars, trimmed.length());
            if (end < trimmed.length()) {
                int sentenceBreak = Math.max(
                        trimmed.lastIndexOf(". ", end),
                        trimmed.lastIndexOf("\n", end)
                );
                if (sentenceBreak > start + (maxChars / 2)) {
                    end = sentenceBreak + 1;
                }
            }
            chunks.add(trimmed.substring(start, end).trim());
            if (end >= trimmed.length()) break;
            start = Math.max(end - overlap, start + 1);
        }
        return chunks;
    }

    private String inferClauseCategory(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("terminat") || lower.contains("notice period")) return "TERMINATION";
        if (lower.contains("liability") || lower.contains("damages")) return "LIABILITY";
        if (lower.contains("indemnif") || lower.contains("hold harmless")) return "INDEMNITY";
        if (lower.contains("confidential") || lower.contains("non-disclosure")) return "CONFIDENTIALITY";
        if (lower.contains("payment") || lower.contains("salary") || lower.contains("fee")) return "PAYMENT";
        if (lower.contains("intellectual property") || lower.contains("copyright")) return "INTELLECTUAL_PROPERTY";
        if (lower.contains("renew")) return "RENEWAL";
        if (lower.contains("arbitration") || lower.contains("dispute")) return "DISPUTE_RESOLUTION";
        if (lower.contains("governing law") || lower.contains("laws of")) return "GOVERNING_LAW";
        if (lower.contains("data protection") || lower.contains("privacy")) return "DATA_PROTECTION";
        return "GENERAL";
    }

    private int estimateTokens(String text) {
        return Math.max(1, text.length() / 4);
    }

    private record SectionBlock(String clauseId, String heading, String text) {}
}
