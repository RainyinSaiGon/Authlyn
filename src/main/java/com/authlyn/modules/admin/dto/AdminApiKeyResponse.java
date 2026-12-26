package com.authlyn.modules.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.authlyn.modules.apikey.ApiKeyEntity;
import com.authlyn.modules.identity.domain.UserEntity;

public record AdminApiKeyResponse(
        UUID id,
        String name,
        String prefix,
        List<String> scopes,
        UUID userId,
        String email,
        String displayName,
        Instant createdAt,
        Instant lastUsedAt,
        Instant expiresAt
) {
    public static AdminApiKeyResponse of(ApiKeyEntity key, UserEntity owner) {
        return new AdminApiKeyResponse(key.getId(), key.getName(), key.getKeyPrefix(), key.getScopes(),
                owner.getId(), owner.getEmail(), owner.getDisplayName(),
                key.getCreatedAt(), key.getLastUsedAt(), key.getExpiresAt());
    }
}
