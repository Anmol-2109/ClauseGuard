package com.contractai.rag;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@TestConfiguration
public class DeterministicEmbeddingTestConfig {

    @Bean(name = "chatModel")
    @Primary
    public ChatModel testChatModel() {
        return new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                return new ChatResponse(List.of(new Generation(
                        new AssistantMessage("Grounded deterministic test summary based on retrieved contract evidence.")
                )));
            }
        };
    }

    @Bean(name = "embeddingModel")
    @Primary
    public EmbeddingModel testEmbeddingModel() {
        return new EmbeddingModel() {
            @Override
            public EmbeddingResponse call(EmbeddingRequest request) {
                List<Embedding> out = new ArrayList<>();
                List<String> inputs = request.getInstructions();
                for (int i = 0; i < inputs.size(); i++) {
                    out.add(new Embedding(embed(inputs.get(i)), i));
                }
                return new EmbeddingResponse(out);
            }

            @Override
            public float[] embed(Document document) {
                return embed(document.getText());
            }

            @Override
            public float[] embed(String text) {
                float[] vec = new float[64];
                if (text != null) {
                    for (String token : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                        if (token.length() > 2) {
                            int idx = Math.floorMod(token.hashCode(), vec.length);
                            vec[idx] += 1.0f;
                        }
                    }
                }
                double norm = 0.0;
                for (float v : vec) norm += v * v;
                norm = Math.sqrt(norm);
                if (norm > 0) {
                    for (int i = 0; i < vec.length; i++) vec[i] /= (float) norm;
                }
                return vec;
            }
        };
    }
}
