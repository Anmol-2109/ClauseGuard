package com.contractai.rag.sparse;

import com.contractai.rag.DocumentChunkEntity;
import com.contractai.rag.RagProperties;
import com.contractai.rag.vector.VectorHit;
import com.contractai.rag.vector.VectorSearchFilter;
import jakarta.annotation.PreDestroy;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class LuceneBm25IndexService {

    private final StandardAnalyzer analyzer = new StandardAnalyzer();
    private final Directory directory;
    private final IndexWriter writer;

    public LuceneBm25IndexService(RagProperties properties) {
        try {
            String dirSetting = properties.luceneIndexDir();
            if ("memory".equalsIgnoreCase(dirSetting)) {
                this.directory = new ByteBuffersDirectory();
            } else {
                Path dirPath = Path.of(dirSetting != null ? dirSetting : "./data/lucene-index").toAbsolutePath();
                Files.createDirectories(dirPath);
                this.directory = FSDirectory.open(dirPath);
            }
            IndexWriterConfig config = new IndexWriterConfig(analyzer);
            config.setSimilarity(new BM25Similarity());
            config.setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
            this.writer = new IndexWriter(directory, config);
            this.writer.commit();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to initialize Lucene BM25 index", e);
        }
    }

    public synchronized void indexChunks(
            List<DocumentChunkEntity> chunks,
            String documentType,
            String jurisdiction
    ) {
        if (chunks.isEmpty()) return;
        try {
            for (DocumentChunkEntity chunk : chunks) {
                Document doc = new Document();
                doc.add(new StringField("chunk_id", chunk.getId().toString(), Field.Store.YES));
                doc.add(new StringField("user_id", chunk.getUserId().toString(), Field.Store.YES));
                doc.add(new StringField("document_id", chunk.getDocumentId().toString(), Field.Store.YES));
                if (documentType != null) {
                    doc.add(new StringField("document_type", documentType, Field.Store.YES));
                }
                if (jurisdiction != null && !jurisdiction.isBlank()) {
                    doc.add(new StringField("jurisdiction", jurisdiction, Field.Store.YES));
                }
                if (chunk.getClauseCategory() != null) {
                    doc.add(new StringField("clause_category", chunk.getClauseCategory(), Field.Store.YES));
                }
                if (chunk.getClauseId() != null) {
                    doc.add(new TextField("clause_id", chunk.getClauseId(), Field.Store.YES));
                }
                if (chunk.getHeading() != null) {
                    doc.add(new TextField("heading", chunk.getHeading(), Field.Store.NO));
                }
                doc.add(new TextField("content", chunk.getContent(), Field.Store.NO));

                writer.updateDocument(new Term("chunk_id", chunk.getId().toString()), doc);
            }
            writer.commit();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to index chunks into Lucene BM25", e);
        }
    }

    public List<VectorHit> search(String queryText, VectorSearchFilter filter, int topK) {
        if (queryText == null || queryText.isBlank()) return List.of();
        try (DirectoryReader reader = DirectoryReader.open(directory)) {
            if (reader.numDocs() == 0) return List.of();

            IndexSearcher searcher = new IndexSearcher(reader);
            searcher.setSimilarity(new BM25Similarity());

            BooleanQuery.Builder bool = new BooleanQuery.Builder();
            bool.add(new TermQuery(new Term("user_id", filter.userId().toString())), BooleanClause.Occur.FILTER);
            if (filter.documentId() != null) {
                bool.add(new TermQuery(new Term("document_id", filter.documentId().toString())), BooleanClause.Occur.FILTER);
            }
            if (filter.documentType() != null) {
                bool.add(new TermQuery(new Term("document_type", filter.documentType())), BooleanClause.Occur.FILTER);
            }
            if (filter.jurisdiction() != null) {
                bool.add(new TermQuery(new Term("jurisdiction", filter.jurisdiction())), BooleanClause.Occur.FILTER);
            }
            if (filter.clauseCategory() != null) {
                bool.add(new TermQuery(new Term("clause_category", filter.clauseCategory())), BooleanClause.Occur.FILTER);
            }

            List<String> tokens = tokenize(queryText);
            if (tokens.isEmpty()) return List.of();

            BooleanQuery.Builder textQuery = new BooleanQuery.Builder();
            for (String token : tokens) {
                textQuery.add(new TermQuery(new Term("content", token)), BooleanClause.Occur.SHOULD);
                textQuery.add(new BoostQuery(new TermQuery(new Term("heading", token)), 1.5f), BooleanClause.Occur.SHOULD);
                textQuery.add(new BoostQuery(new TermQuery(new Term("clause_id", token)), 2.0f), BooleanClause.Occur.SHOULD);
            }
            bool.add(textQuery.build(), BooleanClause.Occur.MUST);

            TopDocs topDocs = searcher.search(bool.build(), topK);
            StoredFields storedFields = searcher.storedFields();
            List<VectorHit> hits = new ArrayList<>();
            for (ScoreDoc sd : topDocs.scoreDocs) {
                Document d = storedFields.document(sd.doc);
                hits.add(new VectorHit(UUID.fromString(d.get("chunk_id")), sd.score));
            }
            return hits;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to search Lucene BM25 index", e);
        }
    }

    public synchronized void deleteByDocumentId(UUID userId, UUID documentId) {
        try {
            BooleanQuery q = new BooleanQuery.Builder()
                    .add(new TermQuery(new Term("user_id", userId.toString())), BooleanClause.Occur.MUST)
                    .add(new TermQuery(new Term("document_id", documentId.toString())), BooleanClause.Occur.MUST)
                    .build();
            writer.deleteDocuments(q);
            writer.commit();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete document from Lucene BM25 index", e);
        }
    }

    private List<String> tokenize(String text) throws IOException {
        List<String> tokens = new ArrayList<>();
        try (TokenStream ts = analyzer.tokenStream("content", text)) {
            CharTermAttribute attr = ts.addAttribute(CharTermAttribute.class);
            ts.reset();
            while (ts.incrementToken()) {
                tokens.add(attr.toString());
            }
            ts.end();
        }
        return tokens;
    }

    @PreDestroy
    public void close() {
        try {
            writer.close();
            directory.close();
        } catch (IOException ignored) {}
    }
}
