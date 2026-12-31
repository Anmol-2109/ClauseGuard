package com.contractai.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record McpToolResult(
        boolean success,
        Object data,
        List<McpCitation> citations,
        String error,
        ExecutionMetadata executionMetadata
) {
    public static McpToolResult ok(
            String toolName,
            McpServerGroup group,
            Object data,
            List<McpCitation> citations,
            long durationMs
    ) {
        return new McpToolResult(
                true,
                data,
                citations != null ? citations : List.of(),
                null,
                new ExecutionMetadata(toolName, group, durationMs, Instant.now())
        );
    }

    public static McpToolResult fail(
            String toolName,
            McpServerGroup group,
            String error,
            long durationMs
    ) {
        return new McpToolResult(
                false,
                null,
                List.of(),
                error,
                new ExecutionMetadata(toolName, group, durationMs, Instant.now())
        );
    }

    public record ExecutionMetadata(
            String toolName,
            McpServerGroup serverGroup,
            long durationMs,
            Instant executedAt
    ) {}
}
