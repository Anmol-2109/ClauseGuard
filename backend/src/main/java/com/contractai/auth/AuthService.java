package com.contractai.auth;

import com.contractai.audit.AuditService;
import com.contractai.auth.dto.*;
import com.contractai.cache.ResilientCacheService;
import com.contractai.common.BadRequestException;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.common.UnauthorizedException;
import com.contractai.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class AuthService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(5);
    private static final Duration OTP_TTL = Duration.ofMinutes(15);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final AuditService auditService;
    private final ResilientCacheService cacheService;
    private final EmailDomainValidator emailDomainValidator;
    private final EmailNotificationService emailNotificationService;
    private final EmailVerificationTokenRepository verificationTokenRepository;
    private final PasswordResetTokenRepository resetTokenRepository;

    @Value("${app.auth.require-email-verification:true}")
    private boolean requireEmailVerification;

    public AuthService(
            UserRepository userRepository,
            UserProfileRepository userProfileRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            AuditService auditService,
            ResilientCacheService cacheService,
            EmailDomainValidator emailDomainValidator,
            EmailNotificationService emailNotificationService,
            EmailVerificationTokenRepository verificationTokenRepository,
            PasswordResetTokenRepository resetTokenRepository
    ) {
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.auditService = auditService;
        this.cacheService = cacheService;
        this.emailDomainValidator = emailDomainValidator;
        this.emailNotificationService = emailNotificationService;
        this.verificationTokenRepository = verificationTokenRepository;
        this.resetTokenRepository = resetTokenRepository;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        emailDomainValidator.validateRealEmail(normalizedEmail);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BadRequestException("An account with this email already exists");
        }

        UserEntity user = new UserEntity();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole("USER");
        user.setEnabled(true);
        user.setEmailVerified(false);
        user = userRepository.save(user);

        UserProfileEntity profile = new UserProfileEntity();
        profile.setUserId(user.getId());
        profile.setFullName(request.fullName().trim());
        profile.setDefaultJurisdiction(request.defaultJurisdiction());
        profile.setPreferredLanguage("en");
        userProfileRepository.save(profile);

        issueVerificationCode(user);
        auditService.record(user.getId(), "USER_REGISTERED", "USER", user.getId().toString(), null);
        return issueTokens(user, profile);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String lockKey = "login_lock:" + normalizedEmail;
        if (cacheService.isNegativelyCached(lockKey)) {
            throw new UnauthorizedException("Account temporarily locked due to repeated failed login attempts. Try again in 5 minutes.");
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
            );
        } catch (BadCredentialsException ex) {
            long attempts = cacheService.incrementCounter("login_fail:" + normalizedEmail, LOCKOUT_DURATION);
            if (attempts >= MAX_FAILED_LOGINS) {
                cacheService.markNegative(lockKey, LOCKOUT_DURATION);
                auditService.record(null, "LOGIN_LOCKED_OUT", "USER", normalizedEmail, "Locked after " + attempts + " failed attempts");
            }
            throw ex;
        }

        cacheService.delete("login_fail:" + normalizedEmail);
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid credentials"));
        if (requireEmailVerification && !user.isEmailVerified()) {
            throw new UnauthorizedException("Email not verified. Please verify your email address before signing in.");
        }
        UserProfileEntity profile = userProfileRepository.findById(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found"));

        auditService.record(user.getId(), "USER_LOGIN", "USER", user.getId().toString(), null);
        return issueTokens(user, profile);
    }

    @Transactional
    public void verifyEmail(VerifyEmailRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BadRequestException("Invalid email or verification code"));
        if (user.isEmailVerified()) {
            return;
        }
        EmailVerificationTokenEntity token = verificationTokenRepository
                .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new BadRequestException("No active verification code found. Please request a new one."));

        if (token.getExpiresAt().isBefore(Instant.now())
                || !token.getTokenHash().equals(sha256(request.code().trim()))) {
            throw new BadRequestException("Invalid or expired verification code");
        }
        token.setUsed(true);
        verificationTokenRepository.save(token);

        user.setEmailVerified(true);
        userRepository.save(user);
        auditService.record(user.getId(), "EMAIL_VERIFIED", "USER", user.getId().toString(), null);
    }

    @Transactional
    public void resendVerification(ResendVerificationRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(user -> {
            if (!user.isEmailVerified()) {
                issueVerificationCode(user);
                auditService.record(user.getId(), "EMAIL_VERIFICATION_RESENT", "USER", user.getId().toString(), null);
            }
        });
    }

    @Transactional
    public void forgotPassword(ForgotPasswordRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        userRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(user -> {
            String code = generateSixDigitCode();
            PasswordResetTokenEntity token = new PasswordResetTokenEntity();
            token.setUserId(user.getId());
            token.setTokenHash(sha256(code));
            token.setExpiresAt(Instant.now().plus(OTP_TTL));
            token.setUsed(false);
            resetTokenRepository.save(token);
            emailNotificationService.sendPasswordResetCode(user.getEmail(), code);
            auditService.record(user.getId(), "PASSWORD_RESET_REQUESTED", "USER", user.getId().toString(), null);
        });
    }

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        UserEntity user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new BadRequestException("Invalid email or reset code"));

        PasswordResetTokenEntity token = resetTokenRepository
                .findTopByUserIdAndUsedFalseOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new BadRequestException("No active password reset code found"));

        if (token.getExpiresAt().isBefore(Instant.now())
                || !token.getTokenHash().equals(sha256(request.code().trim()))) {
            throw new BadRequestException("Invalid or expired password reset code");
        }

        token.setUsed(true);
        resetTokenRepository.save(token);

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setEmailVerified(true);
        userRepository.save(user);

        cacheService.delete("login_lock:" + normalizedEmail);
        cacheService.delete("login_fail:" + normalizedEmail);
        auditService.record(user.getId(), "PASSWORD_RESET_COMPLETED", "USER", user.getId().toString(), null);
    }

    private void issueVerificationCode(UserEntity user) {
        String code = generateSixDigitCode();
        EmailVerificationTokenEntity token = new EmailVerificationTokenEntity();
        token.setUserId(user.getId());
        token.setTokenHash(sha256(code));
        token.setExpiresAt(Instant.now().plus(OTP_TTL));
        token.setUsed(false);
        verificationTokenRepository.save(token);
        emailNotificationService.sendVerificationCode(user.getEmail(), code);
    }

    private String generateSixDigitCode() {
        return String.valueOf(100000 + SECURE_RANDOM.nextInt(900000));
    }

    private String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse refresh(RefreshTokenRequest request) {
        try {
            if (!jwtService.isValidRefreshToken(request.refreshToken())) {
                throw new UnauthorizedException("Invalid or expired refresh token");
            }
            String jti = jwtService.extractTokenId(request.refreshToken());
            if (jti != null && cacheService.get("revoked_rt:" + jti).isPresent()) {
                throw new UnauthorizedException("Refresh token has been revoked");
            }

            UUID userId = jwtService.extractUserId(request.refreshToken());
            UserEntity user = userRepository.findById(userId)
                    .orElseThrow(() -> new UnauthorizedException("User not found"));
            if (!user.isEnabled()) {
                throw new UnauthorizedException("User account is disabled");
            }
            UserProfileEntity profile = userProfileRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("User profile not found"));

            // Rotate refresh token: revoke the used token
            if (jti != null) {
                cacheService.set("revoked_rt:" + jti, "1",
                        Duration.ofMillis(jwtService.remainingTtlMs(request.refreshToken())));
            }
            return issueTokens(user, profile);
        } catch (UnauthorizedException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new UnauthorizedException("Invalid or expired refresh token");
        }
    }

    public void logout(UUID userId, RefreshTokenRequest request) {
        try {
            String jti = jwtService.extractTokenId(request.refreshToken());
            if (jti != null) {
                cacheService.set("revoked_rt:" + jti, "1",
                        Duration.ofMillis(jwtService.remainingTtlMs(request.refreshToken())));
            }
            auditService.record(userId, "USER_LOGOUT", "USER", userId.toString(), null);
        } catch (Exception ignored) {}
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUser(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        UserProfileEntity profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found"));
        return toProfileResponse(user, profile);
    }

    private AuthResponse issueTokens(UserEntity user, UserProfileEntity profile) {
        String access = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refresh = jwtService.generateRefreshToken(user.getId(), user.getEmail(), user.getRole());
        return AuthResponse.of(access, refresh, toProfileResponse(user, profile));
    }

    private UserProfileResponse toProfileResponse(UserEntity user, UserProfileEntity profile) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                profile.getFullName(),
                user.getRole(),
                profile.getDefaultJurisdiction(),
                profile.getPreferredLanguage()
        );
    }
}
