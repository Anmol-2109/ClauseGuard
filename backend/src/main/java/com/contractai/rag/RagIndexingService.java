package com.contractai.rag;

import com.contractai.ai.AiProviderProperties;
import com.contractai.document.DocumentEntity;
import com.contractai.document.DocumentPageEntity;
import com.contractai.rag.chunking.LegalChunkerService;
import com.contractai.rag.sparse.LuceneBm25IndexService;
import com.contractai.rag.vector.VectorIndexPort;
import com.contractai.rag.vector.VectorRecord;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class RagIndexingService {

    private final LegalChunkerService chunkerService;
    private final DocumentChunkRepository chunkRepository;
    private final EmbeddingModel embeddingModel;
    private final AiProviderProperties aiProps;
    private final VectorIndexPort vectorIndex;
    private final LuceneBm25IndexService bm25Index;

    public RagIndexingService(
            LegalChunkerService chunkerService,
            DocumentChunkRepository chunkRepository,
            EmbeddingModel embeddingModel,
            AiProviderProperties aiProps,
            VectorIndexPort vectorIndex,
            LuceneBm25IndexService bm25Index
    ) {
        this.chunkerService = chunkerService;
        this.chunkRepository = chunkRepository;
        this.embeddingModel = embeddingModel;
        this.aiProps = aiProps;
        this.vectorIndex = vectorIndex;
        this.bm25Index = bm25Index;
    }

    @Transactional
    public int indexDocumentVersion(
            DocumentEntity doc,
            UUID versionId,
            List<DocumentPageEntity> pages,
            String jurisdiction
    ) {
        chunkRepository.deleteByDocumentVersionId(versionId);
        vectorIndex.deleteByDocumentId(doc.getUserId(), doc.getId());
        bm25Index.deleteByDocumentId(doc.getUserId(), doc.getId());

        String embModel = aiProps.embedding().model();
        String embVersion = aiProps.embedding().provider() + ":" + embModel;

        List<DocumentChunkEntity> allChunks = chunkerService.chunkPages(
                doc.getUserId(), doc.getId(), versionId, pages, embModel, embVersion);
        if (allChunks.isEmpty()) return 0;

        chunkRepository.saveAll(allChunks);

        List<DocumentChunkEntity> childChunks = allChunks.stream()
                .filter(c -> "CHILD".equals(c.getChunkLevel()))
                .toList();

        if (!childChunks.isEmpty()) {
            List<String> texts = childChunks.stream().map(DocumentChunkEntity::getContent).toList();
            List<float[]> vectors = embeddingModel.embed(texts);

            List<VectorRecord> records = new ArrayList<>(childChunks.size());
            for (int i = 0; i < childChunks.size(); i++) {
                DocumentChunkEntity chunk = childChunks.get(i);
                Map<String, Object> payload = new HashMap<>();
                payload.put("user_id", doc.getUserId().toString());
                payload.put("document_id", doc.getId().toString());
                payload.put("document_version_id", versionId.toString());
                payload.put("document_type", doc.getDocumentType().name());
                if (jurisdiction != null && !jurisdiction.isBlank()) {
                    payload.put("jurisdiction", jurisdiction);
                }
                if (chunk.getClauseCategory() != null) {
                    payload.put("clause_category", chunk.getClauseCategory());
                }
                payload.put("page_number", chunk.getPageNumber());
                if (chunk.getClauseId() != null) {
                    payload.put("clause_id", chunk.getClauseId());
                }

                records.add(new VectorRecord(chunk.getId(), vectors.get(i), payload));
            }
            vectorIndex.upsert(records);
            bm25Index.indexChunks(childChunks, doc.getDocumentType().name(), jurisdiction);
        }

        return childChunks.size();
    }

    public void deleteDocumentIndexes(UUID userId, UUID documentId) {
        vectorIndex.deleteByDocumentId(userId, documentId);
        bm25Index.deleteByDocumentId(userId, documentId);
    }
}
