package com.contractai.observability;

import com.contractai.cache.ResilientCacheService;
import com.contractai.common.BadRequestException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Enforces per-user daily AI token quotas to prevent slow-drip LLM cost abuse.
 */
@Service
public class AiQuotaService {

    private final ResilientCacheService cacheService;

    @Value("${app.ai.daily-token-quota:200000}")
    private long dailyTokenQuota;

    public AiQuotaService(ResilientCacheService cacheService) {
        this.cacheService = cacheService;
    }

    public void checkQuota(UUID userId) {
        if (userId == null || dailyTokenQuota <= 0) return;
        long used = getTokensUsedToday(userId);
        if (used >= dailyTokenQuota) {
            throw new BadRequestException(
                    "Daily AI token quota reached (" + used + "/" + dailyTokenQuota + "). Please try again tomorrow.");
        }
    }

    public void recordTokens(UUID userId, int tokens) {
        if (userId == null || tokens <= 0) return;
        String key = quotaKey(userId);
        long current = getTokensUsedToday(userId);
        cacheService.set(key, String.valueOf(current + tokens), Duration.ofHours(25));
    }

    public long getTokensUsedToday(UUID userId) {
        return cacheService.get(quotaKey(userId))
                .map(val -> {
                    try {
                        return Long.parseLong(val);
                    } catch (NumberFormatException e) {
                        return 0L;
                    }
                })
                .orElse(0L);
    }

    public long getDailyQuota() {
        return dailyTokenQuota;
    }

    public void resetQuota(UUID userId) {
        if (userId == null) return;
        cacheService.set(quotaKey(userId), "0", Duration.ofHours(25));
    }

    private String quotaKey(UUID userId) {
        return "quota:tokens:" + userId + ":" + LocalDate.now();
    }
}
