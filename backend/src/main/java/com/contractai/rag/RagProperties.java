package com.contractai.rag;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rag")
public record RagProperties(
        String vectorStore,
        String qdrantRestUrl,
        String qdrantCollection,
        String qdrantApiKey,
        String luceneIndexDir,
        int parentChunkMaxChars,
        int childChunkMaxChars,
        int childChunkOverlapChars,
        int rrfK,
        double denseWeight,
        double sparseWeight,
        String rerankerProvider,
        String cohereApiKey
) {}
