package com.authlyn.modules.identity.authserver;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.state.RedisSessionStateService;

/** The applications a user allowed on the permission page, and taking that back. */
@Service
public class AuthorizedApplicationService {

    /** Token checks allow this much difference between clocks, so a token lives that much longer. */
    private static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

    private final JdbcClient jdbc;
    private final RedisSessionStateService sessionStateService;
    private final AuditLogService auditLogService;
    private final AuthlynJwtProperties jwtProperties;

    public AuthorizedApplicationService(JdbcClient jdbc, RedisSessionStateService sessionStateService,
                                        AuditLogService auditLogService, AuthlynJwtProperties jwtProperties) {
        this.jdbc = jdbc;
        this.sessionStateService = sessionStateService;
        this.auditLogService = auditLogService;
        this.jwtProperties = jwtProperties;
    }

    public List<AuthorizedApplicationResponse> list(UUID userId) {
        return jdbc.sql("""
                SELECT c.client_id, c.client_name, m.logo_uri, m.homepage_uri, a.authorities, a.granted_at
                FROM oauth2_authorization_consent a
                JOIN oauth2_registered_client c ON c.id = a.registered_client_id
                JOIN oauth_client_metadata m ON m.client_id = c.client_id
                WHERE a.principal_name = ?
                ORDER BY lower(c.client_name), c.client_id""")
                .param(userId.toString())
                .query((row, number) -> new AuthorizedApplicationResponse(
                        row.getString("client_id"), row.getString("client_name"),
                        row.getString("logo_uri"), row.getString("homepage_uri"),
                        ScopeDescription.of(scopes(row.getString("authorities"))),
                        row.getTimestamp("granted_at").toInstant()))
                .list();
    }

    /** The application has to ask again. Whatever it holds stops working now, on every device. */
    @Transactional
    public void withdraw(UUID userId, String clientId) {
        String ofUserAndApplication = " WHERE principal_name = ?"
                + " AND registered_client_id = (SELECT id FROM oauth2_registered_client WHERE client_id = ?)";
        int withdrawn = jdbc.sql("DELETE FROM oauth2_authorization_consent" + ofUserAndApplication)
                .params(userId.toString(), clientId).update();
        if (withdrawn == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found");
        }
        jdbc.sql("DELETE FROM oauth2_authorization" + ofUserAndApplication).params(userId.toString(), clientId).update();
        auditLogService.record(userId, userId, "oauth.grant_revoked", Map.of("clientId", clientId));
        sessionStateService.endApplicationAccess(userId.toString(), clientId, Instant.now(),
                Duration.ofMinutes(jwtProperties.getAccessTokenMinutes()).plus(CLOCK_SKEW));
    }

    /** Spring stores {@code SCOPE_openid,SCOPE_email}. */
    private static List<String> scopes(String authorities) {
        return Arrays.stream(authorities.split(",")).map(authority -> authority.replaceFirst("^SCOPE_", "")).toList();
    }
}
