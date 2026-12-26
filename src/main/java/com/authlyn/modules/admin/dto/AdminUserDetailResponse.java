package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.authlyn.modules.identity.domain.PlatformRole;

public record AdminUserDetailResponse(
        UUID id,
        String email,
        boolean emailVerified,
        String displayName,
        PlatformRole platformRole,
        Instant createdAt,
        Instant lastActiveAt,
        List<AdminOrganizationMembership> organizations,
        List<String> signInMethods,
        boolean twoStepSignIn,
        List<AdminSessionResponse> sessions
) {}
