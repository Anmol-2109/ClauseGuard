package com.contractai.features.compare;

import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentRepository;
import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.DocumentChunkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class ContractComparisonService {

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;

    public ContractComparisonService(
            DocumentRepository documentRepository,
            DocumentChunkRepository chunkRepository
    ) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
    }

    public enum DiffType { ADDED, REMOVED, MODIFIED, UNCHANGED }

    public record ClauseDiff(
            String clauseKey,
            String category,
            DiffType diffType,
            String baseContent,
            String targetContent,
            String significanceExplanation
    ) {}

    public record ComparisonResponse(
            UUID baseDocumentId,
            String baseTitle,
            UUID targetDocumentId,
            String targetTitle,
            int addedCount,
            int removedCount,
            int modifiedCount,
            int unchangedCount,
            List<ClauseDiff> diffs
    ) {}

    @Transactional(readOnly = true)
    public ComparisonResponse compare(
            UUID userId,
            UUID baseDocumentId,
            UUID targetDocumentId,
            UUID baseVersionId,
            UUID targetVersionId
    ) {
        DocumentEntity baseDoc = documentRepository.findByIdAndUserId(baseDocumentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Base document not found"));
        DocumentEntity targetDoc = documentRepository.findByIdAndUserId(targetDocumentId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Target document not found"));

        UUID effBaseVer = baseVersionId != null ? baseVersionId : baseDoc.getCurrentVersionId();
        UUID effTargetVer = targetVersionId != null ? targetVersionId : targetDoc.getCurrentVersionId();

        List<DocumentChunkEntity> baseClauses = loadParentClauses(effBaseVer);
        List<DocumentChunkEntity> targetClauses = loadParentClauses(effTargetVer);

        Map<String, DocumentChunkEntity> baseMap = indexByClauseKey(baseClauses);
        Map<String, DocumentChunkEntity> targetMap = indexByClauseKey(targetClauses);

        Set<String> matchedTargetKeys = new LinkedHashSet<>();
        List<ClauseDiff> diffs = new ArrayList<>();
        int added = 0, removed = 0, modified = 0, unchanged = 0;

        for (var entry : baseMap.entrySet()) {
            String key = entry.getKey();
            DocumentChunkEntity b = entry.getValue();
            DocumentChunkEntity t = targetMap.get(key);

            if (t != null) {
                matchedTargetKeys.add(key);
                if (normalize(b.getContent()).equals(normalize(t.getContent()))) {
                    unchanged++;
                    diffs.add(new ClauseDiff(key, b.getClauseCategory(), DiffType.UNCHANGED,
                            b.getContent(), t.getContent(), "No material change."));
                } else {
                    modified++;
                    diffs.add(new ClauseDiff(key, t.getClauseCategory(), DiffType.MODIFIED,
                            b.getContent(), t.getContent(), explainChange(b.getContent(), t.getContent(), t.getClauseCategory())));
                }
            } else {
                // Semantic/lexical alignment for renumbered or renamed clauses
                String bestTargetKey = findBestSemanticMatch(b, targetMap, matchedTargetKeys);
                if (bestTargetKey != null) {
                    matchedTargetKeys.add(bestTargetKey);
                    DocumentChunkEntity aligned = targetMap.get(bestTargetKey);
                    modified++;
                    diffs.add(new ClauseDiff(key + " → " + bestTargetKey, aligned.getClauseCategory(), DiffType.MODIFIED,
                            b.getContent(), aligned.getContent(),
                            "Renumbered/realigned (" + key + " → " + bestTargetKey + "): "
                                    + explainChange(b.getContent(), aligned.getContent(), aligned.getClauseCategory())));
                } else {
                    removed++;
                    diffs.add(new ClauseDiff(key, b.getClauseCategory(), DiffType.REMOVED,
                            b.getContent(), null, "Clause present in base agreement was removed."));
                }
            }
        }

        for (var entry : targetMap.entrySet()) {
            if (!matchedTargetKeys.contains(entry.getKey())) {
                DocumentChunkEntity t = entry.getValue();
                added++;
                diffs.add(new ClauseDiff(entry.getKey(), t.getClauseCategory(), DiffType.ADDED,
                        null, t.getContent(), "New clause added in revised/target agreement."));
            }
        }

        return new ComparisonResponse(
                baseDoc.getId(), baseDoc.getTitle(),
                targetDoc.getId(), targetDoc.getTitle(),
                added, removed, modified, unchanged, diffs
        );
    }

    private List<DocumentChunkEntity> loadParentClauses(UUID versionId) {
        if (versionId == null) return List.of();
        return chunkRepository.findByDocumentVersionIdOrderByChunkIndexAsc(versionId).stream()
                .filter(c -> "PARENT".equals(c.getChunkLevel()))
                .toList();
    }

    private Map<String, DocumentChunkEntity> indexByClauseKey(List<DocumentChunkEntity> clauses) {
        Map<String, DocumentChunkEntity> map = new LinkedHashMap<>();
        int idx = 1;
        for (DocumentChunkEntity c : clauses) {
            String key = c.getClauseId() != null && !c.getClauseId().isBlank()
                    ? c.getClauseId().toUpperCase(Locale.ROOT)
                    : (c.getHeading() != null && !c.getHeading().isBlank() ? c.getHeading() : "Clause-" + idx);
            map.putIfAbsent(key, c);
            idx++;
        }
        return map;
    }

    private String explainChange(String base, String target, String category) {
        List<String> impacts = new ArrayList<>();
        String combined = (base + " " + target).toLowerCase(Locale.ROOT);
        if (combined.contains("notice") || combined.contains("terminat")) impacts.add("termination conditions");
        if (combined.contains("liability") || combined.contains("cap")) impacts.add("liability limits");
        if (combined.contains("fee") || combined.contains("payment") || combined.contains("salary")) impacts.add("financial obligations");
        if (combined.contains("date") || combined.contains("month") || combined.contains("day")) impacts.add("dates/durations");
        if (impacts.isEmpty()) impacts.add(category != null ? category.toLowerCase(Locale.ROOT) + " obligations" : "clause wording");
        return "Modified " + impacts.stream().collect(Collectors.joining(", ")) + ".";
    }

    private String findBestSemanticMatch(
            DocumentChunkEntity base,
            Map<String, DocumentChunkEntity> targetMap,
            Set<String> alreadyMatched
    ) {
        Set<String> baseTokens = tokenize(base.getContent());
        String bestKey = null;
        double bestScore = 0.0;

        for (var entry : targetMap.entrySet()) {
            if (alreadyMatched.contains(entry.getKey())) continue;
            DocumentChunkEntity candidate = entry.getValue();
            double jaccard = jaccard(baseTokens, tokenize(candidate.getContent()));
            boolean sameCat = base.getClauseCategory() != null && base.getClauseCategory().equals(candidate.getClauseCategory());
            double threshold = sameCat ? 0.30 : 0.45;
            if (jaccard >= threshold && jaccard > bestScore) {
                bestScore = jaccard;
                bestKey = entry.getKey();
            }
        }
        return bestKey;
    }

    private Set<String> tokenize(String text) {
        if (text == null) return Set.of();
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
                .filter(t -> t.length() > 2)
                .collect(Collectors.toSet());
    }

    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        long intersection = a.stream().filter(b::contains).count();
        long union = a.size() + b.size() - intersection;
        return union == 0 ? 0.0 : (double) intersection / union;
    }

    private String normalize(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }
}
