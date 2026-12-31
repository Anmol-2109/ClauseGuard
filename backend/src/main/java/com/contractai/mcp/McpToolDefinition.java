package com.contractai.mcp;

import java.util.Map;

public record McpToolDefinition(
        String name,
        McpServerGroup serverGroup,
        String description,
        Map<String, String> inputSchema
) {}
