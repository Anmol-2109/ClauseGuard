package com.contractai.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai")
public record AiProviderProperties(
        LlmProperties llm,
        EmbeddingProperties embedding
) {
    public record LlmProperties(
            String provider,
            String model,
            Double temperature,
            String openaiApiKey,
            String openaiBaseUrl,
            String anthropicApiKey,
            String ollamaBaseUrl
    ) {}

    public record EmbeddingProperties(
            String provider,
            String model,
            int dimensions,
            String openaiApiKey,
            String openaiBaseUrl,
            String ollamaBaseUrl
    ) {}
}
