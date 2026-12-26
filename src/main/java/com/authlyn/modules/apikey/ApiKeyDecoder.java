package com.authlyn.modules.apikey;

import java.time.Instant;

import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Lets the API accept an API key wherever it accepts an access token. A key becomes the claims that a token with the
 * same rights would have, so controllers and scope checks don't need to know about keys. These claims stay in this
 * process: they are not signed, and nobody can send them in.
 */
public final class ApiKeyDecoder implements JwtDecoder {

    /** Not {@code authlyn-web}, so a key can't reach account endpoints, such as the one that makes keys. */
    static final String CLIENT_ID = "api-key";

    private final ApiKeyService apiKeys;
    private final JwtDecoder accessTokens;

    public ApiKeyDecoder(ApiKeyService apiKeys, JwtDecoder accessTokens) {
        this.apiKeys = apiKeys;
        this.accessTokens = accessTokens;
    }

    @Override
    public Jwt decode(String token) {
        if (!token.startsWith(ApiKeyService.KEY_PREFIX)) {
            return accessTokens.decode(token);
        }
        ApiKeyEntity key = apiKeys.use(token)
                .orElseThrow(() -> new BadJwtException("Unknown, expired or revoked API key"));
        return Jwt.withTokenValue(token)
                .header("typ", "api-key")
                .subject(key.getUserId().toString())
                .claim("client_id", CLIENT_ID)
                .claim("scope", String.join(" ", key.getScopes()))
                .issuedAt(key.getCreatedAt())
                .expiresAt(key.getExpiresAt() == null ? Instant.MAX : key.getExpiresAt())
                .build();
    }
}
