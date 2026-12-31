package com.contractai.features.chat;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('USER', 'ADMIN')")
@Tag(name = "Assistant & Conversations", description = "Grounded contract Q&A and conversation history")
public class AssistantController {

    private final AssistantService assistantService;
    private final ExecutorService sseExecutor = Executors.newCachedThreadPool();

    public AssistantController(AssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping("/assistant/chat")
    @Operation(summary = "Ask a question about an uploaded contract")
    public ResponseEntity<ApiResponse<AssistantService.ChatResponse>> chat(@Valid @RequestBody ChatRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(assistantService.chat(
                SecurityUtils.currentUserId(),
                request.conversationId(),
                request.documentId(),
                request.message(),
                request.jurisdiction(),
                null
        )));
    }

    @PostMapping(value = "/assistant/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Ask a question with SSE streaming agent progress and final answer")
    public SseEmitter chatStream(@Valid @RequestBody ChatRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        SseEmitter emitter = new SseEmitter(120_000L);

        sseExecutor.submit(() -> {
            try {
                var reply = assistantService.chat(
                        userId,
                        request.conversationId(),
                        request.documentId(),
                        request.message(),
                        request.jurisdiction(),
                        event -> {
                            try {
                                emitter.send(SseEmitter.event().name(event.type()).data(event));
                            } catch (Exception ignored) {}
                        }
                );
                emitter.send(SseEmitter.event().name("MESSAGE_COMPLETE").data(reply));
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
        });

        return emitter;
    }

    @GetMapping("/conversations")
    @Operation(summary = "List user conversations")
    public ResponseEntity<ApiResponse<List<ConversationEntity>>> listConversations() {
        return ResponseEntity.ok(ApiResponse.ok(
                assistantService.listConversations(SecurityUtils.currentUserId())));
    }

    @GetMapping("/conversations/{id}")
    @Operation(summary = "Get conversation messages and citations")
    public ResponseEntity<ApiResponse<AssistantService.ConversationDetailResponse>> getConversation(
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                assistantService.getConversation(SecurityUtils.currentUserId(), id)));
    }

    public record ChatRequest(
            UUID conversationId,
            UUID documentId,
            @NotBlank(message = "Message is required")
            @Size(max = 4000, message = "Message must be at most 4000 characters")
            String message,
            @Size(max = 150)
            String jurisdiction
    ) {}
}
