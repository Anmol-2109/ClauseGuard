package com.contractai.ai;

import com.contractai.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System", description = "System and AI provider runtime status")
public class AiStatusController {

    private final AiProviderProperties properties;

    public AiStatusController(AiProviderProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/ai-status")
    @Operation(summary = "Get active LLM and embedding provider configuration (without secrets)")
    public ResponseEntity<ApiResponse<AiStatusResponse>> aiStatus() {
        var llm = properties.llm();
        var emb = properties.embedding();

        boolean llmConfigured = isProviderConfigured(llm.provider(), llm.openaiApiKey(), llm.anthropicApiKey(), llm.ollamaBaseUrl());
        boolean embConfigured = isProviderConfigured(emb.provider(), emb.openaiApiKey(), null, emb.ollamaBaseUrl());

        return ResponseEntity.ok(ApiResponse.ok(new AiStatusResponse(
                llm.provider(),
                llm.model(),
                llmConfigured,
                emb.provider(),
                emb.model(),
                emb.dimensions(),
                embConfigured
        )));
    }

    private boolean isProviderConfigured(String provider, String openAiKey, String anthropicKey, String ollamaUrl) {
        if (provider == null) return false;
        return switch (provider.trim().toLowerCase()) {
            case "openai", "openai-compatible" -> openAiKey != null && !openAiKey.isBlank() && !openAiKey.contains("placeholder");
            case "anthropic" -> anthropicKey != null && !anthropicKey.isBlank() && !anthropicKey.contains("placeholder");
            case "ollama" -> ollamaUrl != null && !ollamaUrl.isBlank();
            default -> false;
        };
    }

    public record AiStatusResponse(
            String llmProvider,
            String llmModel,
            boolean llmConfigured,
            String embeddingProvider,
            String embeddingModel,
            int embeddingDimensions,
            boolean embeddingConfigured
    ) {}
}
