package com.contractai.observability;

import com.contractai.security.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Propagates or generates an X-Request-Id correlation header and populates SLF4J MDC
 * for distributed request tracing and structured log correlation.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "X-Request-Id";

    private final AiMetricsService metricsService;

    public CorrelationIdFilter(AiMetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String incoming = request.getHeader(HEADER_NAME);
        String requestId = (incoming != null && !incoming.isBlank() && incoming.length() <= 64)
                ? incoming.replaceAll("[^a-zA-Z0-9._-]", "")
                : UUID.randomUUID().toString();
        if (requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }

        MDC.put("requestId", requestId);
        response.setHeader(HEADER_NAME, requestId);

        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
                MDC.put("userId", principal.getUserId().toString());
            }
            filterChain.doFilter(request, response);
            int status = response.getStatus();
            if (status >= 400) {
                metricsService.recordHttpError(status, classifyPathGroup(request.getRequestURI()));
            }
        } finally {
            MDC.remove("requestId");
            MDC.remove("userId");
        }
    }

    private String classifyPathGroup(String uri) {
        if (uri == null) return "other";
        if (uri.startsWith("/api/v1/auth")) return "auth";
        if (uri.startsWith("/api/v1/admin")) return "admin";
        if (uri.startsWith("/api/v1/documents")) return "documents";
        if (uri.startsWith("/api/v1/assistant") || uri.startsWith("/api/v1/analysis") || uri.startsWith("/api/v1/compliance")) {
            return "ai";
        }
        return "other";
    }
}
