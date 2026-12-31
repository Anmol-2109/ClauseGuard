package com.contractai.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;

import static org.assertj.core.api.Assertions.assertThat;

class AiProviderConfigTest {

    private final AiProviderConfig config = new AiProviderConfig();

    @Test
    void routesToOllamaByDefault() {
        var props = new AiProviderProperties(
                new AiProviderProperties.LlmProperties("ollama", "llama3.1:8b", 0.1, "sk-x", "https://api.openai.com", "sk-ant-x", "http://localhost:11434"),
                new AiProviderProperties.EmbeddingProperties("ollama", "nomic-embed-text", 768, "sk-x", "https://api.openai.com", "http://localhost:11434")
        );

        ChatModel chat = config.chatModel(props);
        EmbeddingModel emb = config.embeddingModel(props);

        assertThat(chat).isInstanceOf(OllamaChatModel.class);
        assertThat(emb).isInstanceOf(OllamaEmbeddingModel.class);
    }

    @Test
    void routesToOpenAiAndAnthropicWhenConfigured() {
        var props = new AiProviderProperties(
                new AiProviderProperties.LlmProperties("anthropic", "claude-3-5-sonnet-latest", 0.1, "sk-x", "https://api.openai.com", "sk-ant-real", "http://localhost:11434"),
                new AiProviderProperties.EmbeddingProperties("openai", "text-embedding-3-small", 1536, "sk-real", "https://api.openai.com", "http://localhost:11434")
        );

        ChatModel chat = config.chatModel(props);
        EmbeddingModel emb = config.embeddingModel(props);

        assertThat(chat).isInstanceOf(AnthropicChatModel.class);
        assertThat(emb).isInstanceOf(OpenAiEmbeddingModel.class);
    }

    @Test
    void routesToOpenAiCompatibleEndpoint() {
        var props = new AiProviderProperties(
                new AiProviderProperties.LlmProperties("openai-compatible", "gemini-2.5-flash", 0.1, "AIza-real", "https://generativelanguage.googleapis.com/v1beta/openai", "sk-ant-x", "http://localhost:11434"),
                new AiProviderProperties.EmbeddingProperties("openai-compatible", "text-embedding-004", 768, "AIza-real", "https://generativelanguage.googleapis.com/v1beta/openai", "http://localhost:11434")
        );

        ChatModel chat = config.chatModel(props);
        EmbeddingModel emb = config.embeddingModel(props);

        assertThat(chat).isInstanceOf(OpenAiChatModel.class);
        assertThat(emb).isInstanceOf(OpenAiEmbeddingModel.class);
    }
}
