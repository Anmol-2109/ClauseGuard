package com.contractai.document;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class MetadataExtractorService {

    private static final Pattern JURISDICTION_PATTERN = Pattern.compile(
            "(?i)(?:governed\\s+by\\s+(?:the\\s+)?laws\\s+of|governed\\s+by|laws\\s+of)\\s+(?:the\\s+)?(?:State\\s+of\\s+)?([A-Z][A-Za-z\\s,]{2,45}?)(?:\\.|,|;|\\n|$)"
    );
    private static final Pattern EFFECTIVE_DATE_PATTERN = Pattern.compile(
            "(?i)(?:effective(?:\\s+as\\s+of)?|dated\\s+as\\s+of|commencing\\s+on)\\s*:?\\s*([A-Za-z]+\\s+\\d{1,2},?\\s+\\d{4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{4})"
    );
    private static final Pattern EXPIRATION_DATE_PATTERN = Pattern.compile(
            "(?i)(?:expir(?:es|ation\\s+date)|terminat(?:es|ion\\s+date)|end\\s+date)\\s*:?\\s*([A-Za-z]+\\s+\\d{1,2},?\\s+\\d{4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{4})"
    );
    private static final Pattern PARTIES_PATTERN = Pattern.compile(
            "(?i)between\\s+([A-Z][A-Za-z0-9.,\\s&'-]{2,60}?)\\s+(?:and|&)\\s+([A-Z][A-Za-z0-9.,\\s&'-]{2,60}?)(?:\\.|,|\\(|\\n|$)"
    );

    private static final Map<String, List<String>> CLAUSE_KEYWORDS = Map.ofEntries(
            Map.entry("TERMINATION", List.of("termination", "terminate", "notice period", "termination for cause")),
            Map.entry("LIABILITY", List.of("limitation of liability", "liability", "consequential damages", "cap on liability")),
            Map.entry("INDEMNITY", List.of("indemnif", "hold harmless", "indemnity")),
            Map.entry("CONFIDENTIALITY", List.of("confidential", "non-disclosure", "proprietary information")),
            Map.entry("PAYMENT", List.of("payment", "compensation", "fees", "invoice", "salary", "rent")),
            Map.entry("INTELLECTUAL_PROPERTY", List.of("intellectual property", "copyright", "patent", "work for hire", "ownership of work")),
            Map.entry("RENEWAL", List.of("auto-renew", "automatic renewal", "renewal term", "renew")),
            Map.entry("DISPUTE_RESOLUTION", List.of("arbitration", "mediation", "dispute resolution", "jurisdiction", "venue")),
            Map.entry("GOVERNING_LAW", List.of("governing law", "laws of the state", "applicable law")),
            Map.entry("DATA_PROTECTION", List.of("data protection", "gdpr", "privacy", "personal data", "security breach"))
    );

    private final ObjectMapper objectMapper;

    public MetadataExtractorService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public DocumentMetadataEntity extract(UUID versionId, String text, String fallbackJurisdiction) {
        String safeText = text != null ? text : "";
        String lower = safeText.toLowerCase(Locale.ROOT);

        DocumentMetadataEntity meta = new DocumentMetadataEntity();
        meta.setDocumentVersionId(versionId);
        meta.setAgreementType(detectAgreementType(lower));
        meta.setPartiesJson(toJson(extractParties(safeText)));
        meta.setEffectiveDate(firstMatch(EFFECTIVE_DATE_PATTERN, safeText));
        meta.setExpirationDate(firstMatch(EXPIRATION_DATE_PATTERN, safeText));

        String jurisdiction = firstMatch(JURISDICTION_PATTERN, safeText);
        meta.setGoverningJurisdiction(jurisdiction != null ? jurisdiction : fallbackJurisdiction);

        List<String> categories = detectClauseCategories(lower);
        meta.setClauseCategoriesJson(toJson(categories));
        meta.setSummaryNotes("Detected " + categories.size() + " clause categories.");
        return meta;
    }

    private String detectAgreementType(String lower) {
        if (lower.contains("non-disclosure") || lower.contains("confidentiality agreement")) return "Non-Disclosure Agreement (NDA)";
        if (lower.contains("employment agreement") || lower.contains("offer of employment")) return "Employment Agreement";
        if (lower.contains("independent contractor") || lower.contains("freelance")) return "Independent Contractor Agreement";
        if (lower.contains("lease agreement") || lower.contains("rental agreement") || lower.contains("landlord")) return "Lease / Rental Agreement";
        if (lower.contains("loan agreement") || lower.contains("promissory note")) return "Loan / Financial Agreement";
        if (lower.contains("partnership agreement")) return "Partnership Agreement";
        if (lower.contains("master services agreement") || lower.contains("service agreement")) return "Service Agreement";
        if (lower.contains("subscription")) return "Subscription Agreement";
        return "Commercial Contract";
    }

    private List<String> extractParties(String text) {
        Matcher m = PARTIES_PATTERN.matcher(text);
        if (m.find()) {
            return List.of(m.group(1).trim(), m.group(2).trim());
        }
        return List.of();
    }

    private List<String> detectClauseCategories(String lower) {
        List<String> found = new ArrayList<>();
        for (var entry : CLAUSE_KEYWORDS.entrySet()) {
            if (entry.getValue().stream().anyMatch(lower::contains)) {
                found.add(entry.getKey());
            }
        }
        Collections.sort(found);
        return found;
    }

    private String firstMatch(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }
}
