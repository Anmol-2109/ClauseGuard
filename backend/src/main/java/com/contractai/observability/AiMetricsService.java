package com.contractai.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Bounded-cardinality Micrometer metrics for agent executions, MCP tool calls,
 * RAG retrieval latency, and token/cost attribution.
 * Never attaches user IDs or document text to metric labels.
 */
@Service
public class AiMetricsService {

    private final MeterRegistry registry;

    public AiMetricsService(MeterRegistry registry) {
        this.registry = registry;
    }

    public void recordAgentExecution(String taskType, String status, long durationMs) {
        Counter.builder("ci.agent.executions")
                .tag("task_type", safeTag(taskType))
                .tag("status", safeTag(status))
                .register(registry)
                .increment();

        Timer.builder("ci.agent.execution.duration")
                .tag("task_type", safeTag(taskType))
                .register(registry)
                .record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordMcpToolCall(String serverGroup, String toolName, boolean success, long durationMs) {
        Counter.builder("ci.mcp.tool.calls")
                .tag("server_group", safeTag(serverGroup))
                .tag("tool_name", safeTag(toolName))
                .tag("success", String.valueOf(success))
                .register(registry)
                .increment();

        Timer.builder("ci.mcp.tool.duration")
                .tag("server_group", safeTag(serverGroup))
                .register(registry)
                .record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordRagRetrieval(String mode, long durationMs) {
        Timer.builder("ci.rag.retrieval.duration")
                .tag("mode", safeTag(mode))
                .register(registry)
                .record(durationMs, TimeUnit.MILLISECONDS);
    }

    public void recordTokenUsage(String provider, String model, int estimatedTokens) {
        String safeProv = safeTag(provider);
        String safeModel = safeTag(model);
        Counter.builder("ci.ai.tokens.estimated")
                .tag("provider", safeProv)
                .tag("model", safeModel)
                .register(registry)
                .increment(estimatedTokens);

        double ratePer1k = "ollama".equalsIgnoreCase(safeProv) ? 0.0 : 0.0005;
        double costUsd = (estimatedTokens / 1000.0) * ratePer1k;
        if (costUsd > 0) {
            Counter.builder("ci.ai.cost.usd")
                    .tag("provider", safeProv)
                    .tag("model", safeModel)
                    .register(registry)
                    .increment(costUsd);
        }
    }

    public void recordHttpError(int status, String pathGroup) {
        Counter.builder("ci.http.errors")
                .tag("status_family", (status / 100) + "xx")
                .tag("path_group", safeTag(pathGroup))
                .register(registry)
                .increment();
    }

    public void registerGauge(String name, String description, Supplier<Number> supplier) {
        Gauge.builder(name, supplier)
                .description(description)
                .register(registry);
    }

    public MetricsSnapshot snapshot() {
        double agentExecs = sumCounters("ci.agent.executions");
        double agentTimerCount = sumTimerCount("ci.agent.execution.duration");
        double agentTimerTotalMs = sumTimerTotalMs("ci.agent.execution.duration");
        double avgAgentMs = agentTimerCount > 0 ? agentTimerTotalMs / agentTimerCount : 0.0;

        double mcpCalls = sumCounters("ci.mcp.tool.calls");
        double mcpFailures = registry.find("ci.mcp.tool.calls").tag("success", "false").counters()
                .stream().mapToDouble(Counter::count).sum();
        double tokens = sumCounters("ci.ai.tokens.estimated");
        double costUsd = sumCounters("ci.ai.cost.usd");
        double httpErrors = sumCounters("ci.http.errors");

        return new MetricsSnapshot(
                Math.round(agentExecs),
                Math.round(avgAgentMs),
                Math.round(mcpCalls),
                Math.round(mcpFailures),
                Math.round(tokens),
                Math.round(costUsd * 10000.0) / 10000.0,
                Math.round(httpErrors)
        );
    }

    private double sumCounters(String name) {
        return registry.find(name).counters().stream().mapToDouble(Counter::count).sum();
    }

    private double sumTimerCount(String name) {
        return registry.find(name).timers().stream().mapToDouble(Timer::count).sum();
    }

    private double sumTimerTotalMs(String name) {
        return registry.find(name).timers().stream().mapToDouble(t -> t.totalTime(TimeUnit.MILLISECONDS)).sum();
    }

    private String safeTag(String raw) {
        return (raw == null || raw.isBlank()) ? "unknown" : raw.trim().toLowerCase();
    }

    public record MetricsSnapshot(
            long totalAgentExecutions,
            long avgAgentDurationMs,
            long totalMcpToolCalls,
            long failedMcpToolCalls,
            long totalEstimatedTokens,
            double totalEstimatedCostUsd,
            long totalHttpErrors
    ) {}
}
