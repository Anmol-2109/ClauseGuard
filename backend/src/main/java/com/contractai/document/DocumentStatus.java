package com.contractai.document;

public enum DocumentStatus {
    UPLOADED,
    PROCESSING,
    EXTRACTING_TEXT,
    EXTRACTING_METADATA,
    GENERATING_EMBEDDINGS,
    INDEXING,
    COMPLETED,
    FAILED
}
