package com.contractai.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotently provisions an initial ADMIN account when app.admin.enabled=true.
 */
@Component
public class AdminBootstrapRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final UserRepository userRepository;
    private final UserProfileRepository profileRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.enabled:true}")
    private boolean enabled;

    @Value("${app.admin.email:admin@contractai.local}")
    private String adminEmail;

    @Value("${app.admin.password:AdminPass!123}")
    private String adminPassword;

    @Value("${app.admin.full-name:Platform Administrator}")
    private String adminFullName;

    public AdminBootstrapRunner(
            UserRepository userRepository,
            UserProfileRepository profileRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!enabled || adminEmail == null || adminEmail.isBlank() || adminPassword == null || adminPassword.isBlank()) {
            return;
        }
        String normalizedEmail = adminEmail.trim().toLowerCase();
        var existing = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (existing.isPresent()) {
            UserEntity user = existing.get();
            if (!"ADMIN".equalsIgnoreCase(user.getRole()) && userRepository.countByRoleIgnoreCase("ADMIN") == 0) {
                user.setRole("ADMIN");
                userRepository.save(user);
            }
            return;
        }
        if (userRepository.countByRoleIgnoreCase("ADMIN") > 0) {
            return;
        }

        UserEntity admin = new UserEntity();
        admin.setEmail(normalizedEmail);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setRole("ADMIN");
        admin.setEnabled(true);
        admin.setEmailVerified(true);
        admin = userRepository.save(admin);

        UserProfileEntity profile = new UserProfileEntity();
        profile.setUserId(admin.getId());
        profile.setFullName(adminFullName);
        profile.setDefaultJurisdiction("US-CA");
        profileRepository.save(profile);

        log.info("Provisioned initial ADMIN account: {}", normalizedEmail);
    }
}
