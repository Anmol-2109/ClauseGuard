package com.contractai.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * Dispatches verification and password-reset OTP codes.
 * Supports configuring an external email webhook (e.g., Resend/SendGrid relay) and logs
 * dev-mode verification codes clearly when no external relay is configured.
 */
@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);

    @Value("${app.mail.webhook-url:}")
    private String webhookUrl;

    @Value("${app.mail.from:noreply@clauseguard.ai}")
    private String fromAddress;

    public void sendVerificationCode(String toEmail, String code) {
        String subject = "ClauseGuard — Verify your email address";
        String body = "Your ClauseGuard email verification code is: " + code + " (expires in 15 minutes).";
        dispatch(toEmail, subject, body, code, "EMAIL_VERIFICATION");
    }

    public void sendPasswordResetCode(String toEmail, String code) {
        String subject = "ClauseGuard — Password reset code";
        String body = "Your ClauseGuard password reset code is: " + code + " (expires in 15 minutes).";
        dispatch(toEmail, subject, body, code, "PASSWORD_RESET");
    }

    private void dispatch(String toEmail, String subject, String body, String code, String kind) {
        if (webhookUrl != null && !webhookUrl.isBlank()) {
            try {
                RestClient.create().post()
                        .uri(webhookUrl)
                        .body(Map.of("from", fromAddress, "to", toEmail, "subject", subject, "text", body))
                        .retrieve()
                        .toBodilessEntity();
                log.info("Dispatched {} email via webhook to {}", kind, toEmail);
                return;
            } catch (Exception ex) {
                log.warn("Email webhook failed for {} ({}): {}", toEmail, kind, ex.getMessage());
            }
        }
        log.info("[DEV MAILBOX] {} to={} code={}", kind, toEmail, code);
    }
}
