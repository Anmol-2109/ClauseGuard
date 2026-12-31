package com.contractai.mcp;

import com.contractai.observability.AiMetricsService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class McpClientRegistry {

    private final Map<String, RegisteredTool> toolRegistry = new LinkedHashMap<>();
    private final ToolInvocationRepository invocationRepository;
    private final AiMetricsService metricsService;

    public McpClientRegistry(
            List<McpToolProvider> providers,
            ToolInvocationRepository invocationRepository,
            AiMetricsService metricsService
    ) {
        this.invocationRepository = invocationRepository;
        this.metricsService = metricsService;
        for (McpToolProvider provider : providers) {
            for (McpToolDefinition def : provider.definitions()) {
                toolRegistry.put(def.name(), new RegisteredTool(def, provider));
            }
        }
    }

    public List<McpToolDefinition> discoverAllTools() {
        return toolRegistry.values().stream().map(RegisteredTool::definition).toList();
    }

    public List<McpToolDefinition> discoverToolsForAgent(AgentRole role) {
        return toolRegistry.values().stream()
                .map(RegisteredTool::definition)
                .filter(def -> role.canAccess(def.serverGroup()))
                .toList();
    }

    public McpToolResult invoke(
            AgentRole agentRole,
            UUID userId,
            UUID executionId,
            String toolName,
            Map<String, Object> args
    ) {
        RegisteredTool registered = toolRegistry.get(toolName);
        if (registered == null) {
            throw new IllegalArgumentException("Unknown MCP tool: " + toolName);
        }
        McpServerGroup group = registered.definition().serverGroup();
        if (!agentRole.canAccess(group)) {
            throw new AccessDeniedException(
                    "Agent " + agentRole + " is not authorized to invoke " + group + " tool: " + toolName);
        }

        long startNanos = System.nanoTime();
        List<McpCitation> citations = new ArrayList<>();
        try {
            Object data = registered.provider().execute(
                    toolName, userId, args != null ? args : Map.of(), citations);
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            recordTrace(userId, executionId, agentRole, group, toolName, true, durationMs, null);
            return McpToolResult.ok(toolName, group, data, citations, durationMs);
        } catch (Exception ex) {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            recordTrace(userId, executionId, agentRole, group, toolName, false, durationMs, ex.getMessage());
            return McpToolResult.fail(toolName, group, ex.getMessage(), durationMs);
        }
    }

    private void recordTrace(
            UUID userId,
            UUID executionId,
            AgentRole role,
            McpServerGroup group,
            String toolName,
            boolean success,
            long durationMs,
            String errorMessage
    ) {
        ToolInvocationEntity trace = new ToolInvocationEntity();
        trace.setUserId(userId);
        trace.setExecutionId(executionId);
        trace.setAgentId(role.name());
        trace.setServerGroup(group.name());
        trace.setToolName(toolName);
        trace.setSuccess(success);
        trace.setDurationMs(durationMs);
        trace.setErrorMessage(errorMessage);
        invocationRepository.save(trace);
        metricsService.recordMcpToolCall(group.name(), toolName, success, durationMs);
    }

    private record RegisteredTool(McpToolDefinition definition, McpToolProvider provider) {}
}
