package com.contractai.agents.specialists;

import com.contractai.agents.*;
import com.contractai.mcp.AgentRole;
import com.contractai.mcp.McpCitation;
import com.contractai.mcp.McpClientRegistry;
import com.contractai.mcp.McpToolResult;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DraftingAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;
    private final ChatModel chatModel;

    public DraftingAgent(McpClientRegistry mcpClient, ChatModel chatModel) {
        this.mcpClient = mcpClient;
        this.chatModel = chatModel;
    }

    @Override
    public AgentRole role() {
        return AgentRole.DRAFTING;
    }

    @Override
    public String systemPrompt() {
        return "You are the Drafting Agent. Propose balanced alternative contract wording for flagged clauses, explain obligation changes, and state assumptions. Never auto-modify binding agreements.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        if (request.documentId() == null) {
            return new AgentResult(request.taskId(), role(), AgentResult.Status.PARTIAL,
                    "No documentId provided for drafting suggestions.", findings, citations, false,
                    "Missing documentId", (System.nanoTime() - start) / 1_000_000L);
        }

        McpToolResult passages = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "search_contract_documents", Map.of(
                        "query", request.goal(),
                        "documentId", request.documentId().toString(),
                        "topK", 3
                ));
        if (passages.citations() != null) citations.addAll(passages.citations());

        String evidenceSnippet = citations.isEmpty() ? "" : citations.get(0).snippet();
        String fallbackSuggestion = citations.isEmpty()
                ? "No specific clause retrieved to draft an amendment."
                : "Suggested amendment (requires user approval): Clarify mutual notice periods (e.g., 30 days written notice) and cap aggregate liability to fees paid in the prior 12 months.";

        String suggestion = PromptSafetyUtils.safeChatCall(
                chatModel,
                systemPrompt(),
                "Goal: " + request.goal() + "\n" + PromptSafetyUtils.wrapUntrustedEvidence(evidenceSnippet),
                fallbackSuggestion
        );

        findings.put("requiresUserApproval", true);
        findings.put("proposedAmendments", List.of(Map.of(
                "originalExcerpt", evidenceSnippet,
                "suggestedWording", suggestion,
                "assumptions", "Assumes mutual commercial balance; consult qualified counsel before execution.",
                "status", "PENDING_USER_APPROVAL"
        )));

        return new AgentResult(
                request.taskId(), role(), AgentResult.Status.SUCCESS,
                "Generated amendment proposal(s) marked PENDING_USER_APPROVAL.",
                findings, citations, !citations.isEmpty(), null,
                (System.nanoTime() - start) / 1_000_000L
        );
    }
}
