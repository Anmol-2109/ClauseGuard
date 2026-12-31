package com.contractai.mcp;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface McpToolProvider {
    McpServerGroup group();
    List<McpToolDefinition> definitions();
    Object execute(String toolName, UUID userId, Map<String, Object> args, List<McpCitation> citationsOut);
}
