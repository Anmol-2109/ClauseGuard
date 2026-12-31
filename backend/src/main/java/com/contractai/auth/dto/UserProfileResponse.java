package com.contractai.auth.dto;

import java.util.UUID;

public record UserProfileResponse(
        UUID userId,
        String email,
        String fullName,
        String role,
        String defaultJurisdiction,
        String preferredLanguage
) {}
