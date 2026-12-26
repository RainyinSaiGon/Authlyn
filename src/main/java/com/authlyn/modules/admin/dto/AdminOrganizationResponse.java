package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.UUID;

public record AdminOrganizationResponse(
        UUID id,
        String name,
        String slug,
        Instant createdAt,
        long members,
        long roles
) {}
