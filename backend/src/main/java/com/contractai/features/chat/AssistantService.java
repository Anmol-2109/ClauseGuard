package com.contractai.features.chat;

import com.contractai.agents.SupervisorAgent;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.DocumentRepository;
import com.contractai.mcp.McpCitation;
import com.contractai.security.guardrails.AiGuardrailService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

@Service
public class AssistantService {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final DocumentRepository documentRepository;
    private final SupervisorAgent supervisorAgent;
    private final AiGuardrailService guardrailService;
    private final ObjectMapper objectMapper;

    public AssistantService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            DocumentRepository documentRepository,
            SupervisorAgent supervisorAgent,
            AiGuardrailService guardrailService,
            ObjectMapper objectMapper
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.documentRepository = documentRepository;
        this.supervisorAgent = supervisorAgent;
        this.guardrailService = guardrailService;
        this.objectMapper = objectMapper;
    }

    public record ChatResponse(
            UUID conversationId,
            UUID messageId,
            UUID executionId,
            String answer,
            List<McpCitation> citations,
            List<String> suggestedFollowUps
    ) {}

    public record MessageDto(
            UUID id,
            String role,
            String content,
            List<McpCitation> citations,
            UUID executionId,
            Instant createdAt
    ) {}

    public record ConversationDetailResponse(
            UUID id,
            UUID documentId,
            String title,
            List<MessageDto> messages,
            Instant updatedAt
    ) {}

    public ChatResponse chat(
            UUID userId,
            UUID conversationId,
            UUID documentId,
            String message,
            String jurisdiction,
            Consumer<SupervisorAgent.OrchestrationEvent> streamListener
    ) {
        if (documentId != null) {
            documentRepository.findByIdAndUserId(documentId, userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        }

        ConversationEntity conv;
        if (conversationId != null) {
            conv = conversationRepository.findByIdAndUserId(conversationId, userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
        } else {
            conv = new ConversationEntity();
            conv.setUserId(userId);
            conv.setDocumentId(documentId);
            conv.setTitle(message.length() > 80 ? message.substring(0, 80) + "..." : message);
            conv = conversationRepository.save(conv);
        }

        UUID effectiveDocId = documentId != null ? documentId : conv.getDocumentId();

        var guardrail = guardrailService.validateUserQuery(message, effectiveDocId);
        if (!guardrail.allowed()) {
            MessageEntity userMsg = new MessageEntity();
            userMsg.setConversationId(conv.getId());
            userMsg.setRole("USER");
            userMsg.setContent(message);
            messageRepository.save(userMsg);

            MessageEntity refusalMsg = new MessageEntity();
            refusalMsg.setConversationId(conv.getId());
            refusalMsg.setRole("ASSISTANT");
            refusalMsg.setContent(guardrail.refusalMessage());
            refusalMsg.setCitationsJson("[]");
            refusalMsg = messageRepository.save(refusalMsg);

            return new ChatResponse(
                    conv.getId(), refusalMsg.getId(), null,
                    guardrail.refusalMessage(), List.of(), List.of()
            );
        }

        // Build sliding-window conversation history (last 6 messages, bounded)
        List<MessageEntity> priorMsgs = conversationId != null
                ? messageRepository.findByConversationIdOrderByCreatedAtAsc(conv.getId())
                : List.of();
        String historyContext = buildSlidingWindowHistory(priorMsgs);

        MessageEntity userMsg = new MessageEntity();
        userMsg.setConversationId(conv.getId());
        userMsg.setRole("USER");
        userMsg.setContent(message);
        messageRepository.save(userMsg);

        var orchestration = supervisorAgent.orchestrate(
                userId, effectiveDocId, null, message, jurisdiction, null, null, historyContext, streamListener);

        String safeAnswer = guardrailService.sanitizeOutput(orchestration.summary());
        MessageEntity assistantMsg = new MessageEntity();
        assistantMsg.setConversationId(conv.getId());
        assistantMsg.setRole("ASSISTANT");
        assistantMsg.setContent(safeAnswer);
        assistantMsg.setCitationsJson(toJson(orchestration.citations()));
        assistantMsg.setExecutionId(orchestration.executionId());
        assistantMsg = messageRepository.save(assistantMsg);

        return new ChatResponse(
                conv.getId(),
                assistantMsg.getId(),
                orchestration.executionId(),
                safeAnswer,
                orchestration.citations(),
                List.of(
                        "What are the main financial or termination risks in this agreement?",
                        "Are any standard protections missing?"
                )
        );
    }

    @Transactional(readOnly = true)
    public List<ConversationEntity> listConversations(UUID userId) {
        return conversationRepository.findByUserIdOrderByUpdatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public ConversationDetailResponse getConversation(UUID userId, UUID conversationId) {
        ConversationEntity conv = conversationRepository.findByIdAndUserId(conversationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
        List<MessageDto> msgs = messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .map(m -> new MessageDto(
                        m.getId(), m.getRole(), m.getContent(),
                        parseCitations(m.getCitationsJson()), m.getExecutionId(), m.getCreatedAt()))
                .toList();
        return new ConversationDetailResponse(
                conv.getId(), conv.getDocumentId(), conv.getTitle(), msgs, conv.getUpdatedAt());
    }

    private String buildSlidingWindowHistory(List<MessageEntity> priorMsgs) {
        if (priorMsgs == null || priorMsgs.isEmpty()) return null;
        int windowStart = Math.max(0, priorMsgs.size() - 6);
        StringBuilder sb = new StringBuilder();
        if (windowStart > 0) {
            sb.append("Earlier summary: User asked ")
                    .append(windowStart / 2)
                    .append(" prior question(s) starting with '")
                    .append(truncate(priorMsgs.get(0).getContent(), 100))
                    .append("'.\n");
        }
        for (int i = windowStart; i < priorMsgs.size(); i++) {
            MessageEntity m = priorMsgs.get(i);
            sb.append(m.getRole()).append(": ").append(truncate(m.getContent(), 400)).append("\n");
        }
        return sb.toString().trim();
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    private List<McpCitation> parseCitations(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }
}
