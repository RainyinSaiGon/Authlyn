package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.UUID;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;

public record AdminSessionResponse(
        UUID id,
        UUID userId,
        String email,
        String displayName,
        String userAgent,
        Instant createdAt,
        Instant lastSeenAt,
        Instant expiresAt
) {
    public static AdminSessionResponse of(SessionEntity session, UserEntity user) {
        return new AdminSessionResponse(session.getId(), user.getId(), user.getEmail(), user.getDisplayName(),
                session.getUserAgent(), session.getCreatedAt(), session.getLastSeenAt(), session.getExpiresAt());
    }
}
