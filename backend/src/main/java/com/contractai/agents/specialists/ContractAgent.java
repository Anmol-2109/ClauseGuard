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
public class ContractAgent implements SpecialistAgent {

    private final McpClientRegistry mcpClient;
    private final ChatModel chatModel;

    public ContractAgent(McpClientRegistry mcpClient, ChatModel chatModel) {
        this.mcpClient = mcpClient;
        this.chatModel = chatModel;
    }

    @Override
    public AgentRole role() {
        return AgentRole.CONTRACT;
    }

    @Override
    public String systemPrompt() {
        return "You are the Contract Agent. Extract agreement metadata, parties, dates, key obligations, and clauses strictly from retrieved evidence. Distinguish facts from interpretations and never invent clauses.";
    }

    @Override
    public AgentResult execute(AgentTaskRequest request) {
        long start = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        Map<String, Object> findings = new LinkedHashMap<>();

        if (request.documentId() == null) {
            return new AgentResult(request.taskId(), role(), AgentResult.Status.PARTIAL,
                    "No documentId provided for contract extraction.", findings, citations, false,
                    "Missing documentId", elapsedMs(start));
        }

        McpToolResult metaRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "extract_document_metadata", Map.of("documentId", request.documentId().toString()));
        McpToolResult searchRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                "search_contract_documents", Map.of(
                        "query", request.goal(),
                        "documentId", request.documentId().toString(),
                        "topK", 4
                ));

        if (searchRes.citations() != null) citations.addAll(searchRes.citations());

        findings.put("metadata", metaRes.data());
        findings.put("relevantPassages", searchRes.data());

        if (request.targetDocumentId() != null) {
            McpToolResult cmpRes = mcpClient.invoke(role(), request.userId(), request.executionId(),
                    "compare_document_versions", Map.of(
                            "documentId", request.documentId().toString(),
                            "targetDocumentId", request.targetDocumentId().toString()
                    ));
            findings.put("comparison", cmpRes.data());
        }

        boolean sufficient = !citations.isEmpty();
        String evidenceText = citations.stream().limit(4)
                .map(c -> "[Page " + c.pageNumber()
                        + (c.clauseId() != null ? ", " + c.clauseId() : "")
                        + "] " + c.snippet())
                .reduce("", (a, b) -> a + "\n\n" + b);
        String fallback = sufficient
                ? "Extracted contract metadata and " + citations.size() + " supporting clause passages."
                : "No contract passages could be retrieved for this query.";

        String historyBlock = (request.conversationHistory() != null && !request.conversationHistory().isBlank())
                ? "\n<conversation_history>\n" + request.conversationHistory() + "\n</conversation_history>\n"
                : "";

        String summary = PromptSafetyUtils.safeChatCall(
                chatModel,
                systemPrompt() + " Maintain natural conversational continuity with prior turns. Answer concisely in clear, natural plain English based ONLY on the retrieved passages and conversation context. Cite page and section numbers inline. Refuse off-topic non-contract questions.",
                historyBlock + "Question: " + request.goal() + "\n" + PromptSafetyUtils.wrapUntrustedEvidence(evidenceText),
                fallback
        );

        return new AgentResult(
                request.taskId(), role(),
                sufficient ? AgentResult.Status.SUCCESS : AgentResult.Status.PARTIAL,
                summary, findings, citations, sufficient, null, elapsedMs(start)
        );
    }

    private long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
