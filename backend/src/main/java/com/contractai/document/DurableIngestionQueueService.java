package com.contractai.document;

import com.contractai.observability.AiMetricsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Durable Redis-backed document ingestion queue with bounded retries and dead-letter queue (DLQ).
 * Falls back cleanly to Spring @Async execution when Redis is unavailable or disabled.
 */
@Service
public class DurableIngestionQueueService {

    private static final Logger log = LoggerFactory.getLogger(DurableIngestionQueueService.class);
    public static final String QUEUE_KEY = "ci:ingest:queue";
    public static final String DLQ_KEY = "ci:ingest:dlq";
    private static final int MAX_ATTEMPTS = 3;

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final DocumentIngestionService ingestionService;
    private final ObjectMapper objectMapper;

    public DurableIngestionQueueService(
            ObjectProvider<StringRedisTemplate> redisProvider,
            DocumentIngestionService ingestionService,
            ObjectMapper objectMapper,
            AiMetricsService metricsService
    ) {
        this.redisProvider = redisProvider;
        this.ingestionService = ingestionService;
        this.objectMapper = objectMapper;
        metricsService.registerGauge("ci.ingest.queue.depth", "Pending ingestion jobs in Redis queue", this::queueDepth);
        metricsService.registerGauge("ci.ingest.dlq.depth", "Failed ingestion jobs in Redis DLQ", this::dlqDepth);
    }

    public void enqueue(UUID documentId, UUID versionId, String jurisdiction) {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            ingestionService.processAsync(documentId, versionId, jurisdiction);
            return;
        }
        try {
            IngestionJob job = new IngestionJob(documentId, versionId, jurisdiction, 1);
            redis.opsForList().leftPush(QUEUE_KEY, objectMapper.writeValueAsString(job));
        } catch (Exception ex) {
            log.warn("Redis ingestion queue unavailable, falling back to @Async: {}", ex.getMessage());
            ingestionService.processAsync(documentId, versionId, jurisdiction);
        }
    }

    @Scheduled(fixedDelay = 2000)
    public void pollQueue() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return;
        }
        for (int i = 0; i < 5; i++) {
            String raw;
            try {
                raw = redis.opsForList().rightPop(QUEUE_KEY);
            } catch (Exception ex) {
                log.debug("Skipping ingestion queue poll (Redis unavailable): {}", ex.getMessage());
                return;
            }
            if (raw == null) {
                return;
            }
            processRawJob(redis, raw);
        }
    }

    private void processRawJob(StringRedisTemplate redis, String raw) {
        IngestionJob job;
        try {
            job = objectMapper.readValue(raw, IngestionJob.class);
        } catch (Exception ex) {
            log.error("Malformed ingestion job payload, moving to DLQ: {}", raw, ex);
            redis.opsForList().leftPush(DLQ_KEY, raw);
            return;
        }

        try {
            ingestionService.processSync(job.documentId(), job.versionId(), job.jurisdiction());
        } catch (Exception ex) {
            int nextAttempt = job.attempt() + 1;
            if (nextAttempt <= MAX_ATTEMPTS) {
                log.warn("Ingestion job failed (attempt {}/{}), requeuing docId={}",
                        job.attempt(), MAX_ATTEMPTS, job.documentId(), ex);
                try {
                    redis.opsForList().leftPush(QUEUE_KEY, objectMapper.writeValueAsString(
                            new IngestionJob(job.documentId(), job.versionId(), job.jurisdiction(), nextAttempt)));
                } catch (Exception serializeEx) {
                    redis.opsForList().leftPush(DLQ_KEY, raw);
                }
            } else {
                log.error("Ingestion job exhausted {} attempts, moving to DLQ: docId={}",
                        MAX_ATTEMPTS, job.documentId(), ex);
                redis.opsForList().leftPush(DLQ_KEY, raw);
            }
        }
    }

    public long queueDepth() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return 0L;
        try {
            Long size = redis.opsForList().size(QUEUE_KEY);
            return size != null ? size : 0L;
        } catch (Exception ex) {
            return 0L;
        }
    }

    public long dlqDepth() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return 0L;
        try {
            Long size = redis.opsForList().size(DLQ_KEY);
            return size != null ? size : 0L;
        } catch (Exception ex) {
            return 0L;
        }
    }

    public int requeueDlq() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) return 0;
        int moved = 0;
        try {
            String raw;
            while ((raw = redis.opsForList().rightPop(DLQ_KEY)) != null) {
                try {
                    IngestionJob job = objectMapper.readValue(raw, IngestionJob.class);
                    redis.opsForList().leftPush(QUEUE_KEY, objectMapper.writeValueAsString(
                            new IngestionJob(job.documentId(), job.versionId(), job.jurisdiction(), 1)));
                    moved++;
                } catch (Exception parseEx) {
                    log.warn("Dropping unparseable DLQ entry: {}", raw);
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to requeue DLQ items: {}", ex.getMessage());
        }
        return moved;
    }

    public record IngestionJob(UUID documentId, UUID versionId, String jurisdiction, int attempt) {}
}
