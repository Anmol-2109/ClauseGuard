package com.contractai.rag.vector;

import java.util.Map;
import java.util.UUID;

public record VectorRecord(
        UUID chunkId,
        float[] vector,
        Map<String, Object> payload
) {}
