package com.contractai.auth;

import com.contractai.audit.AuditService;
import com.contractai.auth.dto.*;
import com.contractai.cache.ResilientCacheService;
import com.contractai.common.BadRequestException;
import com.contractai.common.ResourceNotFoundException;
import com.contractai.common.UnauthorizedException;
import com.contractai.security.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;

@Service
public class AuthService {

    private static final int MAX_FAILED_LOGINS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(5);

    private final UserRepository userRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final AuditService auditService;
    private final ResilientCacheService cacheService;

    public AuthService(
            UserRepository userRepository,
            UserProfileRepository userProfileRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            AuditService auditService,
            ResilientCacheService cacheService
    ) {
        this.userRepository = userRepository;
        this.userProfileRepository = userProfileRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.auditService = auditService;
        this.cacheService = cacheService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new BadRequestException("An account with this email already exists");
        }

        UserEntity user = new UserEntity();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole("USER");
        user.setEnabled(true);
        user = userRepository.save(user);

        UserProfileEntity profile = new UserProfileEntity();
        profile.setUserId(user.getId());
        profile.setFullName(request.fullName().trim());
        profile.setDefaultJurisdiction(request.defaultJurisdiction());
        profile.setPreferredLanguage("en");
        userProfileRepository.save(profile);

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
        UserProfileEntity profile = userProfileRepository.findById(user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("User profile not found"));

        auditService.record(user.getId(), "USER_LOGIN", "USER", user.getId().toString(), null);
        return issueTokens(user, profile);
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
