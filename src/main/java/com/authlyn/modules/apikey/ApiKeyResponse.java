package com.authlyn.modules.apikey;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ApiKeyResponse(
        UUID id,
        String name,
        String prefix,
        List<String> scopes,
        Instant createdAt,
        Instant lastUsedAt,
        Instant expiresAt
) {
    static ApiKeyResponse of(ApiKeyEntity key) {
        return new ApiKeyResponse(key.getId(), key.getName(), key.getKeyPrefix(), key.getScopes(), key.getCreatedAt(),
                key.getLastUsedAt(), key.getExpiresAt());
    }
}
