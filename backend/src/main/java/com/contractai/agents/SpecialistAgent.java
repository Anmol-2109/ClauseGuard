package com.contractai.agents;

import com.contractai.mcp.AgentRole;

public interface SpecialistAgent {
    AgentRole role();
    String systemPrompt();
    AgentResult execute(AgentTaskRequest request);
}
