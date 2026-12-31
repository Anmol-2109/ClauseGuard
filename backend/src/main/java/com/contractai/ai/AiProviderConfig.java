package com.contractai.ai;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.anthropic.api.AnthropicApi;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Provider-agnostic AI configuration.
 * Routes ChatModel and EmbeddingModel purely from environment/YAML configuration
 * so switching between OpenAI, OpenAI-compatible (e.g. Gemini), Anthropic, or local Ollama
 * requires zero code changes.
 */
@Configuration
public class AiProviderConfig {

    @Bean
    @Primary
    public ChatModel chatModel(AiProviderProperties props) {
        var llm = props.llm();
        String provider = llm.provider() == null ? "ollama" : llm.provider().trim().toLowerCase();
        double temp = llm.temperature() != null ? llm.temperature() : 0.1;

        return switch (provider) {
            case "openai", "openai-compatible" -> {
                OpenAiApi api = OpenAiApi.builder()
                        .baseUrl(llm.openaiBaseUrl())
                        .apiKey(llm.openaiApiKey())
                        .build();
                yield OpenAiChatModel.builder()
                        .openAiApi(api)
                        .defaultOptions(OpenAiChatOptions.builder()
                                .model(llm.model())
                                .temperature(temp)
                                .build())
                        .build();
            }
            case "anthropic" -> {
                AnthropicApi api = AnthropicApi.builder()
                        .apiKey(llm.anthropicApiKey())
                        .build();
                yield AnthropicChatModel.builder()
                        .anthropicApi(api)
                        .defaultOptions(AnthropicChatOptions.builder()
                                .model(llm.model())
                                .temperature(temp)
                                .build())
                        .build();
            }
            case "ollama" -> {
                OllamaApi api = OllamaApi.builder()
                        .baseUrl(llm.ollamaBaseUrl())
                        .build();
                yield OllamaChatModel.builder()
                        .ollamaApi(api)
                        .defaultOptions(OllamaOptions.builder()
                                .model(llm.model())
                                .temperature(temp)
                                .build())
                        .build();
            }
            default -> throw new IllegalArgumentException("Unsupported LLM_PROVIDER: " + provider);
        };
    }

    @Bean
    @Primary
    public EmbeddingModel embeddingModel(AiProviderProperties props) {
        var emb = props.embedding();
        String provider = emb.provider() == null ? "ollama" : emb.provider().trim().toLowerCase();

        return switch (provider) {
            case "openai", "openai-compatible" -> {
                OpenAiApi api = OpenAiApi.builder()
                        .baseUrl(emb.openaiBaseUrl())
                        .apiKey(emb.openaiApiKey())
                        .build();
                yield new OpenAiEmbeddingModel(
                        api,
                        MetadataMode.EMBED,
                        OpenAiEmbeddingOptions.builder()
                                .model(emb.model())
                                .build()
                );
            }
            case "ollama" -> {
                OllamaApi api = OllamaApi.builder()
                        .baseUrl(emb.ollamaBaseUrl())
                        .build();
                yield OllamaEmbeddingModel.builder()
                        .ollamaApi(api)
                        .defaultOptions(OllamaOptions.builder()
                                .model(emb.model())
                                .build())
                        .build();
            }
            default -> throw new IllegalArgumentException("Unsupported EMBEDDING_PROVIDER: " + provider);
        };
    }
}
