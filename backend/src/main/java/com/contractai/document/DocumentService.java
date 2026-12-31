package com.contractai.document;

import com.contractai.audit.AuditService;
import com.contractai.cache.ResilientCacheService;
import com.contractai.common.BadRequestException;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.dto.*;
import com.contractai.document.storage.FileValidationService;
import com.contractai.document.storage.ObjectStorageService;
import com.contractai.rag.RagIndexingService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentPageRepository pageRepository;
    private final DocumentMetadataRepository metadataRepository;
    private final FileValidationService validationService;
    private final ObjectStorageService storageService;
    private final DocumentIngestionService ingestionService;
    private final DurableIngestionQueueService durableIngestionQueueService;
    private final RagIndexingService ragIndexingService;
    private final AuditService auditService;
    private final ResilientCacheService cacheService;
    private final ObjectMapper objectMapper;

    public DocumentService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentPageRepository pageRepository,
            DocumentMetadataRepository metadataRepository,
            FileValidationService validationService,
            ObjectStorageService storageService,
            DocumentIngestionService ingestionService,
            DurableIngestionQueueService durableIngestionQueueService,
            RagIndexingService ragIndexingService,
            AuditService auditService,
            ResilientCacheService cacheService,
            ObjectMapper objectMapper
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.pageRepository = pageRepository;
        this.metadataRepository = metadataRepository;
        this.validationService = validationService;
        this.storageService = storageService;
        this.ingestionService = ingestionService;
        this.durableIngestionQueueService = durableIngestionQueueService;
        this.ragIndexingService = ragIndexingService;
        this.auditService = auditService;
        this.cacheService = cacheService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public DocumentSummaryResponse uploadNewDocument(
            UUID userId,
            MultipartFile file,
            String title,
            DocumentType documentType,
            String jurisdiction
    ) {
        byte[] bytes = readBytes(file);
        var validated = validationService.validate(file, bytes);

        DocumentEntity doc = new DocumentEntity();
        doc.setUserId(userId);
        doc.setTitle(title != null && !title.isBlank() ? title.trim() : stripExtension(validated.filename()));
        doc.setDocumentType(documentType != null ? documentType : DocumentType.CONTRACT);
        doc.setSearchable(false);
        doc = documentRepository.save(doc);

        DocumentVersionEntity version = createAndStoreVersion(userId, doc.getId(), 1, bytes, validated);
        doc.setCurrentVersionId(version.getId());
        doc = documentRepository.save(doc);

        auditService.record(userId, "DOCUMENT_UPLOADED", "DOCUMENT", doc.getId().toString(),
                "Uploaded " + validated.filename() + " (v1)");

        triggerIngestionAfterCommit(doc.getId(), version.getId(), jurisdiction);
        return toSummary(doc, version, null);
    }

    @Transactional
    public DocumentVersionResponse uploadNewVersion(
            UUID userId,
            UUID documentId,
            MultipartFile file,
            String jurisdiction
    ) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        byte[] bytes = readBytes(file);
        var validated = validationService.validate(file, bytes);

        var existing = versionRepository.findByDocumentIdAndChecksumSha256(documentId, validated.checksumSha256());
        if (existing.isPresent()) {
            throw new BadRequestException("This exact file version has already been uploaded (duplicate SHA-256 checksum)");
        }

        int nextVersion = versionRepository.findTopByDocumentIdOrderByVersionNumberDesc(documentId)
                .map(v -> v.getVersionNumber() + 1)
                .orElse(1);

        DocumentVersionEntity version = createAndStoreVersion(userId, documentId, nextVersion, bytes, validated);
        doc.setCurrentVersionId(version.getId());
        doc.setSearchable(false);
        documentRepository.save(doc);

        auditService.record(userId, "DOCUMENT_VERSION_UPLOADED", "DOCUMENT", documentId.toString(),
                "Uploaded v" + nextVersion + " (" + validated.filename() + ")");

        triggerIngestionAfterCommit(documentId, version.getId(), jurisdiction);
        return toVersionResponse(version);
    }

    @Transactional(readOnly = true)
    public List<DocumentSummaryResponse> listDocuments(UUID userId, DocumentType type, String search) {
        List<DocumentEntity> docs = type != null
                ? documentRepository.findByUserIdAndDocumentTypeOrderByUpdatedAtDesc(userId, type)
                : documentRepository.findByUserIdOrderByUpdatedAtDesc(userId);

        String query = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";
        List<DocumentEntity> filtered = docs.stream()
                .filter(d -> query.isEmpty() || d.getTitle().toLowerCase(Locale.ROOT).contains(query))
                .toList();

        // Batch-fetch versions and metadata in 2 queries to eliminate N+1 queries
        List<UUID> versionIds = filtered.stream()
                .map(DocumentEntity::getCurrentVersionId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<UUID, DocumentVersionEntity> versionMap = versionIds.isEmpty()
                ? Map.of()
                : versionRepository.findAllById(versionIds).stream()
                        .collect(Collectors.toMap(DocumentVersionEntity::getId, Function.identity()));

        Map<UUID, DocumentMetadataEntity> metaMap = versionIds.isEmpty()
                ? Map.of()
                : metadataRepository.findAllById(versionIds).stream()
                        .collect(Collectors.toMap(DocumentMetadataEntity::getDocumentVersionId, Function.identity()));

        return filtered.stream()
                .map(doc -> {
                    UUID vid = doc.getCurrentVersionId();
                    DocumentVersionEntity latest = vid != null ? versionMap.get(vid) : null;
                    DocumentMetadataEntity meta = vid != null ? metaMap.get(vid) : null;
                    return toSummary(doc, latest, meta);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentDetailResponse getDocument(UUID userId, UUID documentId) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        DocumentVersionEntity current = doc.getCurrentVersionId() != null
                ? versionRepository.findById(doc.getCurrentVersionId()).orElse(null)
                : null;
        DocumentMetadataEntity meta = current != null
                ? metadataRepository.findById(current.getId()).orElse(null)
                : null;
        List<DocumentPageResponse> pages = current != null
                ? pageRepository.findByDocumentVersionIdOrderByPageNumberAsc(current.getId()).stream()
                        .map(p -> new DocumentPageResponse(p.getPageNumber(), p.getHeading(), p.getContent()))
                        .toList()
                : List.of();

        return new DocumentDetailResponse(
                doc.getId(),
                doc.getTitle(),
                doc.getDocumentType(),
                doc.isSearchable(),
                current != null ? toVersionResponse(current) : null,
                meta != null ? toMetadataResponse(meta) : null,
                pages,
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }

    @Transactional
    public DocumentSummaryResponse updateDocument(UUID userId, UUID documentId, UpdateDocumentRequest request) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        doc.setTitle(request.title().trim());
        if (request.documentType() != null) {
            doc.setDocumentType(request.documentType());
        }
        doc = documentRepository.save(doc);

        DocumentVersionEntity latest = doc.getCurrentVersionId() != null
                ? versionRepository.findById(doc.getCurrentVersionId()).orElse(null)
                : null;
        DocumentMetadataEntity meta = latest != null
                ? metadataRepository.findById(latest.getId()).orElse(null)
                : null;
        return toSummary(doc, latest, meta);
    }

    @Transactional(readOnly = true)
    public DocumentStatusResponse getStatus(UUID userId, UUID documentId) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        DocumentVersionEntity current = doc.getCurrentVersionId() != null
                ? versionRepository.findById(doc.getCurrentVersionId())
                        .orElseThrow(() -> new ResourceNotFoundException("Document version not found"))
                : null;
        if (current == null) {
            throw new ResourceNotFoundException("No versions found for document");
        }
        return new DocumentStatusResponse(
                doc.getId(),
                current.getId(),
                current.getVersionNumber(),
                current.getStatus(),
                doc.isSearchable(),
                current.getPageCount(),
                current.getErrorMessage(),
                current.getUpdatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<DocumentVersionResponse> listVersions(UUID userId, UUID documentId) {
        requireOwnedDocument(userId, documentId);
        return versionRepository.findByDocumentIdOrderByVersionNumberDesc(documentId).stream()
                .map(this::toVersionResponse)
                .toList();
    }

    @Transactional
    public DocumentStatusResponse retryIngestion(UUID userId, UUID documentId) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        DocumentVersionEntity current = doc.getCurrentVersionId() != null
                ? versionRepository.findById(doc.getCurrentVersionId())
                        .orElseThrow(() -> new ResourceNotFoundException("Document version not found"))
                : null;
        if (current == null) {
            throw new ResourceNotFoundException("No versions found for document");
        }
        current.setStatus(DocumentStatus.UPLOADED);
        current.setErrorMessage(null);
        versionRepository.save(current);

        doc.setSearchable(false);
        documentRepository.save(doc);

        triggerIngestionAfterCommit(doc.getId(), current.getId(), null);
        return new DocumentStatusResponse(
                doc.getId(),
                current.getId(),
                current.getVersionNumber(),
                current.getStatus(),
                doc.isSearchable(),
                current.getPageCount(),
                current.getErrorMessage(),
                current.getUpdatedAt()
        );
    }

    @Transactional
    public void deleteDocument(UUID userId, UUID documentId) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        ragIndexingService.deleteDocumentIndexes(userId, documentId);
        List<DocumentVersionEntity> versions = versionRepository.findByDocumentIdOrderByVersionNumberDesc(documentId);
        for (DocumentVersionEntity v : versions) {
            storageService.deleteObject(v.getStorageKey());
        }
        documentRepository.delete(doc);
        auditService.record(userId, "DOCUMENT_DELETED", "DOCUMENT", documentId.toString(), null);
    }

    @Transactional(readOnly = true)
    public DownloadPayload downloadCurrentVersion(UUID userId, UUID documentId) {
        DocumentEntity doc = requireOwnedDocument(userId, documentId);
        DocumentVersionEntity current = doc.getCurrentVersionId() != null
                ? versionRepository.findById(doc.getCurrentVersionId())
                        .orElseThrow(() -> new ResourceNotFoundException("Document version not found"))
                : null;
        if (current == null) {
            throw new ResourceNotFoundException("No versions found for document");
        }
        byte[] bytes = storageService.getObject(current.getStorageKey());
        return new DownloadPayload(current.getOriginalFilename(), current.getContentType(), bytes);
    }

    public record DownloadPayload(String filename, String contentType, byte[] bytes) {}

    private DocumentEntity requireOwnedDocument(UUID userId, UUID documentId) {
        String negKey = "doc:" + userId + ":" + documentId;
        if (cacheService.isNegativelyCached(negKey)) {
            throw new ResourceNotFoundException("Document not found");
        }
        return documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> {
                    cacheService.markNegative(negKey, java.time.Duration.ofSeconds(30));
                    return new ResourceNotFoundException("Document not found");
                });
    }

    private DocumentVersionEntity createAndStoreVersion(
            UUID userId,
            UUID documentId,
            int versionNumber,
            byte[] bytes,
            FileValidationService.ValidatedFile validated
    ) {
        String storageKey = String.format("users/%s/docs/%s/v%d/%s",
                userId, documentId, versionNumber, sanitizeFilename(validated.filename()));
        storageService.putObject(storageKey, bytes, validated.contentType());

        DocumentVersionEntity version = new DocumentVersionEntity();
        version.setDocumentId(documentId);
        version.setVersionNumber(versionNumber);
        version.setOriginalFilename(validated.filename());
        version.setContentType(validated.contentType());
        version.setFileSizeBytes(bytes.length);
        version.setChecksumSha256(validated.checksumSha256());
        version.setStorageKey(storageKey);
        version.setStatus(DocumentStatus.UPLOADED);
        return versionRepository.save(version);
    }

    private void triggerIngestionAfterCommit(UUID documentId, UUID versionId, String jurisdiction) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    durableIngestionQueueService.enqueue(documentId, versionId, jurisdiction);
                }
            });
        } else {
            durableIngestionQueueService.enqueue(documentId, versionId, jurisdiction);
        }
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("Failed to read uploaded file");
        }
    }

    private String stripExtension(String filename) {
        int idx = filename.lastIndexOf('.');
        return idx > 0 ? filename.substring(0, idx) : filename;
    }

    private String sanitizeFilename(String filename) {
        return filename.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private DocumentSummaryResponse toSummary(
            DocumentEntity doc, DocumentVersionEntity latest, DocumentMetadataEntity meta) {
        return new DocumentSummaryResponse(
                doc.getId(),
                doc.getTitle(),
                doc.getDocumentType(),
                doc.isSearchable(),
                doc.getCurrentVersionId(),
                latest != null ? latest.getVersionNumber() : 0,
                latest != null ? latest.getStatus() : DocumentStatus.UPLOADED,
                latest != null ? latest.getPageCount() : 0,
                meta != null ? meta.getAgreementType() : null,
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }

    private DocumentVersionResponse toVersionResponse(DocumentVersionEntity v) {
        return new DocumentVersionResponse(
                v.getId(),
                v.getVersionNumber(),
                v.getOriginalFilename(),
                v.getContentType(),
                v.getFileSizeBytes(),
                v.getChecksumSha256(),
                v.getStatus(),
                v.getErrorMessage(),
                v.getPageCount(),
                v.getCreatedAt(),
                v.getUpdatedAt()
        );
    }

    private DocumentMetadataResponse toMetadataResponse(DocumentMetadataEntity meta) {
        return new DocumentMetadataResponse(
                meta.getAgreementType(),
                parseStringList(meta.getPartiesJson()),
                meta.getEffectiveDate(),
                meta.getExpirationDate(),
                meta.getGoverningJurisdiction(),
                parseStringList(meta.getClauseCategoriesJson()),
                meta.getSummaryNotes()
        );
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
