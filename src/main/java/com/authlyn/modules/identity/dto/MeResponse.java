package com.authlyn.modules.identity.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MeResponse(
        UUID userId,
        String email,
        boolean emailVerified,
        String displayName,
        Instant createdAt,
        boolean hasPassword,
        List<LinkedIdentity> identities
) {
    /** A social account that signs in to this user. The provider does not always share an email. */
    public record LinkedIdentity(String provider, String email) {}
}
