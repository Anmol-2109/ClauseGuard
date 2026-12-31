package com.contractai.security.ratelimit;

import com.contractai.common.ApiResponse;
import com.contractai.security.UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final TokenBucketRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    @Value("${app.security.rate-limit.enabled:true}")
    private boolean enabled;

    @Value("${app.security.rate-limit.auth-capacity:15}")
    private int authCapacity;

    @Value("${app.security.rate-limit.ai-capacity:25}")
    private int aiCapacity;

    @Value("${app.security.rate-limit.general-capacity:120}")
    private int generalCapacity;

    public RateLimitFilter(TokenBucketRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!enabled || request.getDispatcherType() != DispatcherType.REQUEST) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        if (path.startsWith("/actuator/") || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs")) {
            filterChain.doFilter(request, response);
            return;
        }

        String actorKey = resolveActorKey(request);
        String bucketKey;
        int capacity;
        double refillPerSec;

        if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/register")) {
            bucketKey = "auth:" + getClientIp(request);
            capacity = authCapacity;
            refillPerSec = 0.25;
        } else if (path.startsWith("/api/v1/assistant/")
                || path.startsWith("/api/v1/agents/")
                || path.startsWith("/api/v1/analysis/")
                || path.startsWith("/api/v1/compliance/")
                || path.startsWith("/api/v1/amendments/")) {
            bucketKey = "ai:" + actorKey;
            capacity = aiCapacity;
            refillPerSec = 0.4;
        } else {
            bucketKey = "api:" + actorKey;
            capacity = generalCapacity;
            refillPerSec = 2.0;
        }

        if (!rateLimiter.tryConsume(bucketKey, capacity, refillPerSec)) {
            response.setStatus(429);
            response.setHeader("Retry-After", "5");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write(objectMapper.writeValueAsString(
                    ApiResponse.fail("RATE_LIMITED", "Too many requests. Please slow down and retry shortly.")));
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolveActorKey(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            return principal.getUserId().toString();
        }
        return getClientIp(request);
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
