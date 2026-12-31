package com.contractai.rag.vector;

import java.util.UUID;

public record VectorHit(UUID chunkId, double score) {}
