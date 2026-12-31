package com.contractai.document;

import com.contractai.document.parsing.DocumentParserService;
import com.contractai.document.parsing.ExtractedPage;
import com.contractai.document.parsing.ParsedDocument;
import com.contractai.document.storage.ObjectStorageService;
import com.contractai.rag.RagIndexingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class DocumentIngestionService {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionService.class);

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentPageRepository pageRepository;
    private final DocumentMetadataRepository metadataRepository;
    private final ObjectStorageService storageService;
    private final DocumentParserService parserService;
    private final MetadataExtractorService metadataExtractor;
    private final RagIndexingService ragIndexingService;

    public DocumentIngestionService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentPageRepository pageRepository,
            DocumentMetadataRepository metadataRepository,
            ObjectStorageService storageService,
            DocumentParserService parserService,
            MetadataExtractorService metadataExtractor,
            RagIndexingService ragIndexingService
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.pageRepository = pageRepository;
        this.metadataRepository = metadataRepository;
        this.storageService = storageService;
        this.parserService = parserService;
        this.metadataExtractor = metadataExtractor;
        this.ragIndexingService = ragIndexingService;
    }

    @Async("documentIngestionExecutor")
    public void processAsync(UUID documentId, UUID versionId, String requestedJurisdiction) {
        processSync(documentId, versionId, requestedJurisdiction);
    }

    @Transactional
    public void processSync(UUID documentId, UUID versionId, String requestedJurisdiction) {
        DocumentEntity document = documentRepository.findById(documentId).orElse(null);
        DocumentVersionEntity version = versionRepository.findById(versionId).orElse(null);
        if (document == null || version == null) {
            return;
        }

        try {
            updateStatus(version, DocumentStatus.PROCESSING, null);

            byte[] bytes = storageService.getObject(version.getStorageKey());

            updateStatus(version, DocumentStatus.EXTRACTING_TEXT, null);
            ParsedDocument parsed = parserService.parse(bytes, version.getContentType());

            pageRepository.deleteByDocumentVersionId(versionId);
            List<DocumentPageEntity> pageEntities = parsed.pages().stream()
                    .map(p -> toPageEntity(versionId, p))
                    .toList();
            pageRepository.saveAll(pageEntities);

            version.setPageCount(parsed.pageCount());
            version.setExtractedText(parsed.fullText());

            updateStatus(version, DocumentStatus.EXTRACTING_METADATA, null);
            DocumentMetadataEntity metadata = metadataExtractor.extract(
                    versionId, parsed.fullText(), requestedJurisdiction);
            metadataRepository.save(metadata);

            updateStatus(version, DocumentStatus.GENERATING_EMBEDDINGS, null);
            updateStatus(version, DocumentStatus.INDEXING, null);
            int indexedChunks = ragIndexingService.indexDocumentVersion(
                    document, versionId, pageEntities, metadata.getGoverningJurisdiction());

            updateStatus(version, DocumentStatus.COMPLETED, null);
            document.setSearchable(true);
            documentRepository.save(document);

            log.info("Document ingestion completed: docId={}, versionId={}, pages={}, chunks={}",
                    documentId, versionId, parsed.pageCount(), indexedChunks);
        } catch (Exception ex) {
            log.error("Document ingestion failed: docId={}, versionId={}", documentId, versionId, ex);
            updateStatus(version, DocumentStatus.FAILED, ex.getMessage());
            document.setSearchable(false);
            documentRepository.save(document);
        }
    }

    private void updateStatus(DocumentVersionEntity version, DocumentStatus status, String errorMessage) {
        version.setStatus(status);
        version.setErrorMessage(errorMessage);
        versionRepository.save(version);
    }

    private DocumentPageEntity toPageEntity(UUID versionId, ExtractedPage page) {
        DocumentPageEntity entity = new DocumentPageEntity();
        entity.setDocumentVersionId(versionId);
        entity.setPageNumber(page.pageNumber());
        entity.setHeading(page.heading());
        entity.setContent(page.content());
        return entity;
    }
}
