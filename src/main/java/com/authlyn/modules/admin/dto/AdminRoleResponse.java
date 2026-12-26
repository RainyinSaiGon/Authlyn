package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminRoleResponse(
        UUID id,
        String key,
        String name,
        String description,
        boolean systemRole,
        AdminOrganizationRef organization,
        long assignments,
        Instant createdAt
) {}
