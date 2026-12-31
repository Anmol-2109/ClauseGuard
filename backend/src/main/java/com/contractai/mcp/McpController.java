package com.contractai.mcp;

import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/mcp")
@Tag(name = "MCP Tools", description = "Model Context Protocol tool discovery, invocation, and tracing")
public class McpController {

    private final McpClientRegistry mcpClient;
    private final ToolInvocationRepository invocationRepository;

    public McpController(McpClientRegistry mcpClient, ToolInvocationRepository invocationRepository) {
        this.mcpClient = mcpClient;
        this.invocationRepository = invocationRepository;
    }

    @GetMapping("/tools")
    @Operation(summary = "Discover all registered MCP tools (optionally filtered by agent role)")
    public ResponseEntity<ApiResponse<List<McpToolDefinition>>> listTools(
            @RequestParam(value = "agentRole", required = false) AgentRole agentRole
    ) {
        List<McpToolDefinition> tools = agentRole != null
                ? mcpClient.discoverToolsForAgent(agentRole)
                : mcpClient.discoverAllTools();
        return ResponseEntity.ok(ApiResponse.ok(tools));
    }

    @PostMapping("/invoke")
    @Operation(summary = "Invoke an MCP tool with authenticated user scope and agent permission check")
    public ResponseEntity<ApiResponse<McpToolResult>> invoke(@RequestBody InvokeRequest request) {
        AgentRole role = request.agentRole() != null ? request.agentRole() : AgentRole.SUPERVISOR;
        McpToolResult result = mcpClient.invoke(
                role,
                SecurityUtils.currentUserId(),
                null,
                request.toolName(),
                request.arguments()
        );
        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    @GetMapping("/traces")
    @Operation(summary = "List recent MCP tool invocation traces for the authenticated user")
    public ResponseEntity<ApiResponse<List<ToolInvocationEntity>>> traces() {
        return ResponseEntity.ok(ApiResponse.ok(
                invocationRepository.findTop50ByUserIdOrderByCreatedAtDesc(SecurityUtils.currentUserId())));
    }

    public record InvokeRequest(
            @NotBlank String toolName,
            AgentRole agentRole,
            Map<String, Object> arguments
    ) {}
}
