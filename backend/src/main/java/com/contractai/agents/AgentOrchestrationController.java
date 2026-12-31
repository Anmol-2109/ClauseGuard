package com.contractai.agents;

import com.contractai.agents.persistence.AgentExecutionEntity;
import com.contractai.agents.persistence.AgentExecutionRepository;
import com.contractai.agents.persistence.AgentTaskEntity;
import com.contractai.common.ApiResponse;
import com.contractai.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/v1/agents")
@Tag(name = "Agent Orchestration", description = "Multi-agent Supervisor workflows and SSE progress streaming")
public class AgentOrchestrationController {

    private final SupervisorAgent supervisorAgent;
    private final AgentExecutionRepository executionRepository;
    private final ExecutorService sseExecutor = Executors.newCachedThreadPool();

    public AgentOrchestrationController(
            SupervisorAgent supervisorAgent,
            AgentExecutionRepository executionRepository
    ) {
        this.supervisorAgent = supervisorAgent;
        this.executionRepository = executionRepository;
    }

    @PostMapping("/execute")
    @Operation(summary = "Execute a multi-agent workflow synchronously")
    public ResponseEntity<ApiResponse<SupervisorAgent.OrchestrationResponse>> execute(
            @RequestBody ExecuteWorkflowRequest request
    ) {
        var result = supervisorAgent.orchestrate(
                SecurityUtils.currentUserId(),
                request.documentId(),
                request.targetDocumentId(),
                request.goal(),
                request.jurisdiction(),
                request.requirements(),
                request.taskType(),
                null
        );
        return ResponseEntity.ok(ApiResponse.ok(result));
    }

    @PostMapping(value = "/execute/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Execute a multi-agent workflow with real-time SSE progress events")
    public SseEmitter executeStream(@RequestBody ExecuteWorkflowRequest request) {
        UUID userId = SecurityUtils.currentUserId();
        SseEmitter emitter = new SseEmitter(120_000L);

        sseExecutor.submit(() -> {
            try {
                supervisorAgent.orchestrate(
                        userId,
                        request.documentId(),
                        request.targetDocumentId(),
                        request.goal(),
                        request.jurisdiction(),
                        request.requirements(),
                        request.taskType(),
                        event -> {
                            try {
                                emitter.send(SseEmitter.event().name(event.type()).data(event));
                            } catch (Exception ignored) {}
                        }
                );
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
        });

        return emitter;
    }

    @GetMapping("/executions")
    @Operation(summary = "List recent agent executions for the current user")
    public ResponseEntity<ApiResponse<List<AgentExecutionEntity>>> listExecutions() {
        return ResponseEntity.ok(ApiResponse.ok(
                executionRepository.findTop30ByUserIdOrderByCreatedAtDesc(SecurityUtils.currentUserId())));
    }

    @GetMapping("/executions/{id}")
    @Operation(summary = "Get agent execution details and specialist task breakdown")
    public ResponseEntity<ApiResponse<ExecutionDetailResponse>> getExecution(@PathVariable UUID id) {
        UUID userId = SecurityUtils.currentUserId();
        AgentExecutionEntity exec = supervisorAgent.getExecution(userId, id);
        List<AgentTaskEntity> tasks = supervisorAgent.getExecutionTasks(userId, id);
        return ResponseEntity.ok(ApiResponse.ok(new ExecutionDetailResponse(exec, tasks)));
    }

    public record ExecuteWorkflowRequest(
            @NotBlank String goal,
            UUID documentId,
            UUID targetDocumentId,
            String jurisdiction,
            List<String> requirements,
            SupervisorAgent.TaskType taskType
    ) {}

    public record ExecutionDetailResponse(
            AgentExecutionEntity execution,
            List<AgentTaskEntity> tasks
    ) {}
}
