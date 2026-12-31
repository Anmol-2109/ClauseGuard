package com.contractai.admin;

import com.contractai.agents.persistence.AgentExecutionEntity;
import com.contractai.agents.persistence.AgentExecutionRepository;
import com.contractai.ai.AiProviderProperties;
import com.contractai.audit.AuditLogEntity;
import com.contractai.audit.AuditLogRepository;
import com.contractai.audit.AuditService;
import com.contractai.auth.UserEntity;
import com.contractai.auth.UserProfileEntity;
import com.contractai.auth.UserProfileRepository;
import com.contractai.auth.UserRepository;
import com.contractai.common.BadRequestException;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.document.*;
import com.contractai.observability.AiMetricsService;
import com.contractai.observability.AiQuotaService;
import com.contractai.rag.eval.EvaluationRunEntity;
import com.contractai.rag.eval.EvaluationRunRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final UserProfileRepository profileRepository;
    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final AgentExecutionRepository executionRepository;
    private final AuditLogRepository auditLogRepository;
    private final EvaluationRunRepository evaluationRunRepository;
    private final DurableIngestionQueueService ingestionQueueService;
    private final AiMetricsService metricsService;
    private final AiQuotaService quotaService;
    private final AiProviderProperties aiProps;
    private final AuditService auditService;
    private final ObjectProvider<StringRedisTemplate> redisProvider;

    @Value("${app.storage.type:local}")
    private String storageType;

    @Value("${app.rag.vector-store:in-memory}")
    private String vectorStoreType;

    @Value("${app.rag.qdrant-rest-url:http://localhost:6333}")
    private String qdrantRestUrl;

    public AdminService(
            UserRepository userRepository,
            UserProfileRepository profileRepository,
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            AgentExecutionRepository executionRepository,
            AuditLogRepository auditLogRepository,
            EvaluationRunRepository evaluationRunRepository,
            DurableIngestionQueueService ingestionQueueService,
            AiMetricsService metricsService,
            AiQuotaService quotaService,
            AiProviderProperties aiProps,
            AuditService auditService,
            ObjectProvider<StringRedisTemplate> redisProvider
    ) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.executionRepository = executionRepository;
        this.auditLogRepository = auditLogRepository;
        this.evaluationRunRepository = evaluationRunRepository;
        this.ingestionQueueService = ingestionQueueService;
        this.metricsService = metricsService;
        this.quotaService = quotaService;
        this.aiProps = aiProps;
        this.auditService = auditService;
        this.redisProvider = redisProvider;
    }

    @Transactional(readOnly = true)
    public ObservabilityOverview getObservabilityOverview() {
        List<DependencyHealth> dependencies = List.of(
                checkPostgres(),
                checkRedis(),
                checkQdrant(),
                new DependencyHealth("Storage", "UP", storageType),
                new DependencyHealth("LLM (" + aiProps.llm().provider() + ")", "UP", aiProps.llm().model()),
                new DependencyHealth("Embeddings (" + aiProps.embedding().provider() + ")", "UP", aiProps.embedding().model())
        );

        var failedVersions = versionRepository.findTop20ByStatusOrderByUpdatedAtDesc(DocumentStatus.FAILED)
                .stream()
                .map(v -> new FailedVersionItem(
                        v.getId(),
                        v.getDocumentId(),
                        v.getOriginalFilename(),
                        v.getErrorMessage(),
                        v.getUpdatedAt()))
                .toList();

        var recentTraces = executionRepository.findTop20ByOrderByCreatedAtDesc().stream()
                .map(e -> new AgentTraceItem(
                        e.getId(),
                        e.getUserId(),
                        e.getTaskType(),
                        e.getStatus(),
                        e.getDurationMs(),
                        e.getRetriesUsed(),
                        e.getCreatedAt()))
                .toList();

        var recentAudits = auditLogRepository.findTop30ByOrderByCreatedAtDesc().stream()
                .map(a -> new AuditEventItem(
                        a.getId(),
                        a.getUserId(),
                        a.getAction(),
                        a.getResourceType(),
                        a.getResourceId(),
                        a.getCreatedAt()))
                .toList();

        var recentEvals = evaluationRunRepository.findTop20ByOrderByCreatedAtDesc().stream()
                .map(r -> new EvaluationSummaryItem(
                        r.getId(),
                        r.getDatasetName(),
                        r.getRetrievalMode(),
                        r.getRecallAtK(),
                        r.getMrr(),
                        r.getNdcgAtK(),
                        r.getAvgLatencyMs(),
                        r.getCreatedAt()))
                .toList();

        return new ObservabilityOverview(
                Instant.now(),
                userRepository.count(),
                documentRepository.count(),
                ingestionQueueService.queueDepth(),
                ingestionQueueService.dlqDepth(),
                metricsService.snapshot(),
                dependencies,
                failedVersions,
                recentTraces,
                recentAudits,
                recentEvals
        );
    }

    @Transactional(readOnly = true)
    public List<AdminUserItem> listUsers() {
        List<UserEntity> users = userRepository.findAll();
        Map<UUID, UserProfileEntity> profiles = profileRepository.findAll().stream()
                .collect(Collectors.toMap(UserProfileEntity::getUserId, Function.identity(), (a, b) -> a));
        long dailyQuota = quotaService.getDailyQuota();
        return users.stream()
                .sorted(Comparator.comparing(UserEntity::getCreatedAt).reversed())
                .map(u -> {
                    UserProfileEntity p = profiles.get(u.getId());
                    return new AdminUserItem(
                            u.getId(),
                            u.getEmail(),
                            p != null ? p.getFullName() : u.getEmail(),
                            u.getRole(),
                            u.isEnabled(),
                            quotaService.getTokensUsedToday(u.getId()),
                            dailyQuota,
                            u.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional
    public AdminUserItem updateUserRole(UUID adminId, UUID targetUserId, String role) {
        if (adminId.equals(targetUserId)) {
            throw new BadRequestException("Administrators cannot change their own role.");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase();
        if (!normalized.equals("USER") && !normalized.equals("ADMIN")) {
            throw new BadRequestException("Role must be USER or ADMIN.");
        }
        UserEntity user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if ("ADMIN".equals(normalized) && !"ADMIN".equalsIgnoreCase(user.getRole())
                && userRepository.countByRoleIgnoreCase("ADMIN") >= 1) {
            throw new BadRequestException("Only one ADMIN account is permitted in the database.");
        }
        user.setRole(normalized);
        user = userRepository.save(user);
        auditService.record(adminId, "ADMIN_ROLE_UPDATED", "USER", targetUserId.toString(), "role=" + normalized);
        return toAdminUserItem(user);
    }

    @Transactional
    public AdminUserItem updateUserStatus(UUID adminId, UUID targetUserId, boolean enabled) {
        if (adminId.equals(targetUserId)) {
            throw new BadRequestException("Administrators cannot disable their own account.");
        }
        UserEntity user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        user.setEnabled(enabled);
        user = userRepository.save(user);
        auditService.record(adminId, "ADMIN_USER_STATUS_UPDATED", "USER", targetUserId.toString(), "enabled=" + enabled);
        return toAdminUserItem(user);
    }

    public void resetUserQuota(UUID adminId, UUID targetUserId) {
        if (!userRepository.existsById(targetUserId)) {
            throw new ResourceNotFoundException("User not found");
        }
        quotaService.resetQuota(targetUserId);
        auditService.record(adminId, "ADMIN_QUOTA_RESET", "USER", targetUserId.toString(), null);
    }

    public int requeueDlq(UUID adminId) {
        int moved = ingestionQueueService.requeueDlq();
        auditService.record(adminId, "ADMIN_DLQ_REQUEUE", "INGESTION_QUEUE", "dlq", "moved=" + moved);
        return moved;
    }

    @Transactional
    public void retryFailedVersion(UUID adminId, UUID versionId) {
        DocumentVersionEntity version = versionRepository.findById(versionId)
                .orElseThrow(() -> new ResourceNotFoundException("Document version not found"));
        version.setStatus(DocumentStatus.UPLOADED);
        version.setErrorMessage(null);
        versionRepository.save(version);
        ingestionQueueService.enqueue(version.getDocumentId(), version.getId(), null);
        auditService.record(adminId, "ADMIN_VERSION_RETRIED", "DOCUMENT_VERSION", versionId.toString(), null);
    }

    private AdminUserItem toAdminUserItem(UserEntity u) {
        UserProfileEntity p = profileRepository.findById(u.getId()).orElse(null);
        return new AdminUserItem(
                u.getId(),
                u.getEmail(),
                p != null ? p.getFullName() : u.getEmail(),
                u.getRole(),
                u.isEnabled(),
                quotaService.getTokensUsedToday(u.getId()),
                quotaService.getDailyQuota(),
                u.getCreatedAt()
        );
    }

    private DependencyHealth checkPostgres() {
        try {
            long count = userRepository.count();
            return new DependencyHealth("PostgreSQL", "UP", "Users: " + count);
        } catch (Exception ex) {
            return new DependencyHealth("PostgreSQL", "DOWN", ex.getMessage());
        }
    }

    private DependencyHealth checkRedis() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return new DependencyHealth("Redis", "DISABLED", "In-memory fallback active");
        }
        try {
            String pong = redis.getConnectionFactory() != null
                    ? redis.getConnectionFactory().getConnection().ping()
                    : null;
            return new DependencyHealth("Redis", "UP", pong != null ? pong : "Connected");
        } catch (Exception ex) {
            return new DependencyHealth("Redis", "DOWN", ex.getMessage());
        }
    }

    private DependencyHealth checkQdrant() {
        if (!"qdrant".equalsIgnoreCase(vectorStoreType)) {
            return new DependencyHealth("Vector Store", "UP", vectorStoreType);
        }
        try {
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(1500);
            factory.setReadTimeout(1500);
            RestClient.builder().requestFactory(factory).build()
                    .get().uri(qdrantRestUrl + "/collections").retrieve().toBodilessEntity();
            return new DependencyHealth("Qdrant", "UP", qdrantRestUrl);
        } catch (Exception ex) {
            return new DependencyHealth("Qdrant", "DOWN", ex.getMessage());
        }
    }

    public record DependencyHealth(String name, String status, String detail) {}

    public record FailedVersionItem(UUID versionId, UUID documentId, String filename, String errorMessage, Instant updatedAt) {}

    public record AgentTraceItem(UUID id, UUID userId, String taskType, String status, long durationMs, int retriesUsed, Instant createdAt) {}

    public record AuditEventItem(UUID id, UUID userId, String action, String resourceType, String resourceId, Instant createdAt) {}

    public record EvaluationSummaryItem(UUID id, String datasetName, String retrievalMode, double recallAtK, double mrr, double ndcgAtK, double avgLatencyMs, Instant createdAt) {}

    public record ObservabilityOverview(
            Instant timestamp,
            long totalUsers,
            long totalDocuments,
            long ingestionQueueDepth,
            long ingestionDlqDepth,
            AiMetricsService.MetricsSnapshot metrics,
            List<DependencyHealth> dependencies,
            List<FailedVersionItem> failedVersions,
            List<AgentTraceItem> recentAgentTraces,
            List<AuditEventItem> recentAuditEvents,
            List<EvaluationSummaryItem> recentEvaluations
    ) {}

    public record AdminUserItem(
            UUID id,
            String email,
            String fullName,
            String role,
            boolean enabled,
            long tokensUsedToday,
            long dailyQuota,
            Instant createdAt
    ) {}
}
