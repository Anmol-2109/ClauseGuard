package com.contractai.mcp;

import java.util.EnumSet;
import java.util.Set;

public enum AgentRole {
    SUPERVISOR(EnumSet.of(McpServerGroup.DOCUMENT, McpServerGroup.RAG, McpServerGroup.DATABASE)),
    CONTRACT(EnumSet.of(McpServerGroup.DOCUMENT, McpServerGroup.RAG, McpServerGroup.DATABASE)),
    POLICY(EnumSet.of(McpServerGroup.DOCUMENT, McpServerGroup.RAG)),
    REGULATORY(EnumSet.of(McpServerGroup.REGULATORY, McpServerGroup.RAG)),
    RISK(EnumSet.of(McpServerGroup.RISK, McpServerGroup.RAG, McpServerGroup.REGULATORY)),
    COMPLIANCE(EnumSet.of(McpServerGroup.COMPLIANCE, McpServerGroup.RAG, McpServerGroup.REGULATORY)),
    DRAFTING(EnumSet.of(McpServerGroup.DOCUMENT, McpServerGroup.RAG, McpServerGroup.COMPLIANCE));

    private final Set<McpServerGroup> allowedGroups;

    AgentRole(Set<McpServerGroup> allowedGroups) {
        this.allowedGroups = allowedGroups;
    }

    public boolean canAccess(McpServerGroup group) {
        return allowedGroups.contains(group);
    }
}
