package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AdminAuditEventResponse(
        UUID id,
        String eventType,
        AdminUserRef actor,
        AdminUserRef target,
        AdminOrganizationRef organization,
        Map<String, String> details,
        Instant createdAt
) {}
