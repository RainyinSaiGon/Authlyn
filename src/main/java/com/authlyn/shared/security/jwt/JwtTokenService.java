package com.authlyn.shared.security.jwt;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class JwtTokenService {

    /** The {@code aud} of tokens that may call Authlyn's own API. */
    public static final String API_AUDIENCE = "authlyn-api";

    /** The {@code client_id} of Authlyn's own frontend, which every token issued here is for. */
    public static final String OWN_CLIENT_ID = "authlyn-web";

    /** What every user may do through the frontend. Membership and org roles are checked as well. */
    private static final Set<String> OWN_CLIENT_SCOPES = Set.of("orgs:read", "orgs:write");

    private final JwtEncoder jwtEncoder;
    private final AuthlynJwtProperties properties;

    public JwtTokenService(JwtEncoder jwtEncoder, AuthlynJwtProperties properties) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
    }

    public String issueAccessToken(UUID userId) {
        return issueAccessToken(userId, null);
    }

    public String issueAccessToken(UUID userId, UUID sessionId) {
        return issueAccessToken(userId, sessionId, Set.of());
    }

    /** {@code scopes} are added to what every user gets. They go in the space-separated {@code scope} claim, which Spring maps to {@code SCOPE_*} authorities. */
    public String issueAccessToken(UUID userId, UUID sessionId, Set<String> scopes) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder builder = JwtClaimsSet.builder()
                .issuer(properties.getIssuer())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofMinutes(properties.getAccessTokenMinutes())))
                .subject(userId.toString())
                .audience(List.of(API_AUDIENCE))
                .claim("client_id", OWN_CLIENT_ID)
                .id(UUID.randomUUID().toString());

        if (sessionId != null) {
            builder.claim("sid", sessionId.toString());
        }

        TreeSet<String> granted = new TreeSet<>(OWN_CLIENT_SCOPES);
        granted.addAll(scopes);
        builder.claim("scope", String.join(" ", granted));

        JwtClaimsSet claims = builder.build();
        return jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
    }

    public Instant accessTokenExpiresAt() {
        return Instant.now().plus(Duration.ofMinutes(properties.getAccessTokenMinutes()));
    }
}
