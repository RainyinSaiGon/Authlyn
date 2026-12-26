package com.authlyn.modules.identity.authserver;

import java.security.Principal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.state.RedisSessionStateService;

/**
 * Stores authorizations with Spring's JDBC service, and adds what Authlyn promises about them:
 * <ul>
 *   <li>token values are stored only as SHA-256 hashes;</li>
 *   <li>an authorization belongs to the session it was given in, and can't be used once that session ends
 *       (a service's own token has no session);</li>
 *   <li>a refresh token that comes back after it was exchanged ends its authorization;</li>
 *   <li>an access token that is ended early is refused by Authlyn's own API too.</li>
 * </ul>
 */
@Service
public class SessionAuthorizationService implements OAuth2AuthorizationService {

    /** Marks a hash, so that saving an authorization that was read earlier doesn't hash its tokens again. */
    private static final String HASHED = "sha256:";

    /** The column each kind of token is looked up by. */
    private static final Map<String, String> TOKEN_COLUMNS = Map.of(
            "state", "state",
            "code", "authorization_code_value",
            "access_token", "access_token_value",
            "refresh_token", "refresh_token_value",
            "id_token", "oidc_id_token_value");

    private static final List<String> ANY_TOKEN_COLUMNS =
            List.of("access_token_value", "refresh_token_value");

    private static final List<Class<? extends OAuth2Token>> TOKEN_TYPES = List.of(OAuth2AuthorizationCode.class,
            OAuth2AccessToken.class, OAuth2RefreshToken.class, OidcIdToken.class);

    private final JdbcOAuth2AuthorizationService authorizations;
    private final RegisteredClientRepository clients;
    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;
    private final RedisSessionStateService sessionStateService;

    public SessionAuthorizationService(JdbcOperations jdbcOperations, RegisteredClientRepository clients,
                                       AuditLogService auditLogService, RedisSessionStateService sessionStateService) {
        this.authorizations = new JdbcOAuth2AuthorizationService(jdbcOperations, clients);
        this.clients = clients;
        this.jdbc = JdbcClient.create(jdbcOperations);
        this.auditLogService = auditLogService;
        this.sessionStateService = sessionStateService;
    }

    @Override
    @Transactional
    public void save(OAuth2Authorization authorization) {
        OAuth2Authorization stored = authorizations.findById(authorization.getId());
        OAuth2Authorization hashed = withHashedTokens(authorization);
        if (AuthorizationGrantType.CLIENT_CREDENTIALS.equals(authorization.getAuthorizationGrantType())) {
            authorizations.save(hashed);
            if (stored == null) {
                deleteFinished(authorization.getPrincipalName());
            } else if (hashed.getAccessToken().isInvalidated()) {
                refuseAccessToken(hashed);
            }
            return;
        }
        if (stored == null && hashed.getAccessToken() != null) {
            // It was ended while this request was issuing tokens for it.
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
        }
        authorizations.save(hashed);
        if (stored == null) {
            Authentication user = authorization.getAttribute(Principal.class.getName());
            jdbc.sql("UPDATE oauth2_authorization SET session_id = ? WHERE id = ?")
                    .params(UUID.fromString((String) user.getDetails()), authorization.getId()).update();
            deleteFinished(authorization.getPrincipalName());
        } else if (stored.getRefreshToken() != null) {
            String previous = stored.getRefreshToken().getToken().getTokenValue();
            if (!previous.equals(hashed.getRefreshToken().getToken().getTokenValue())) {
                jdbc.sql("INSERT INTO oauth2_used_refresh_token (token_hash, authorization_id) VALUES (?, ?)")
                        .params(previous, authorization.getId()).update();
            }
        }
        if (stored != null && hashed.getAccessToken() != null && hashed.getAccessToken().isInvalidated()) {
            refuseAccessToken(hashed);
        }
    }

    /** Ends the newest access token everywhere it is checked with Authlyn. */
    private void refuseAccessToken(OAuth2Authorization authorization) {
        OAuth2Authorization.Token<OAuth2AccessToken> token = authorization.getAccessToken();
        if (token != null) {
            sessionStateService.denyToken((String) token.getClaims().get("jti"), token.getToken().getExpiresAt());
        }
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        authorizations.remove(authorization);
    }

    @Override
    public OAuth2Authorization findById(String id) {
        return authorizations.findById(id);
    }

    @Override
    @Transactional
    public OAuth2Authorization findByToken(String token, OAuth2TokenType tokenType) {
        if (tokenType == null) {
            // Revocation and introspection don't know what they were sent.
            return ANY_TOKEN_COLUMNS.stream().map(column -> findUsable(column, token, hash(token)))
                    .filter(Objects::nonNull).findFirst().orElse(null);
        }
        String column = TOKEN_COLUMNS.get(tokenType.getValue());
        if (column == null) {
            return null;
        }
        String stored = "state".equals(column) ? token : hash(token);
        OAuth2Authorization authorization = findUsable(column, token, stored);
        if (authorization == null && OAuth2TokenType.REFRESH_TOKEN.equals(tokenType)) {
            endIfUsedBefore(stored);
        }
        return authorization;
    }

    /** Leaves out what belongs to a session that ended or to an application that was disabled. */
    private OAuth2Authorization findUsable(String column, String token, String stored) {
        return jdbc.sql("""
                SELECT a.id FROM oauth2_authorization a
                JOIN oauth2_registered_client c ON c.id = a.registered_client_id
                JOIN oauth_client_metadata m ON m.client_id = c.client_id
                LEFT JOIN sessions s ON s.id = a.session_id
                WHERE m.enabled
                AND (a.authorization_grant_type = 'client_credentials'
                     OR s.revoked_at IS NULL AND s.expires_at > CURRENT_TIMESTAMP)
                AND a.""" + column + " = ?")
                .param(stored).query(String.class).optional()
                .map(authorizations::findById)
                .map(authorization -> withOriginalToken(authorization, token, stored))
                .orElse(null);
    }

    private void endIfUsedBefore(String refreshTokenHash) {
        jdbc.sql("SELECT authorization_id FROM oauth2_used_refresh_token WHERE token_hash = ?")
                .param(refreshTokenHash).query(String.class).optional()
                .map(authorizations::findById)
                .ifPresent(authorization -> {
                    authorizations.remove(authorization);
                    refuseAccessToken(authorization);
                    auditLogService.record(null, UUID.fromString(authorization.getPrincipalName()),
                            "oauth.refresh_reuse_detected",
                            Map.of("clientId", clients.findById(authorization.getRegisteredClientId()).getClientId()));
                });
    }

    /** Clears out what the user's earlier sign-ins left behind, so that the table doesn't grow forever. */
    private void deleteFinished(String userId) {
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.sql("""
                DELETE FROM oauth2_authorization
                WHERE principal_name = ? AND created_at < ?
                AND (access_token_expires_at IS NULL OR access_token_expires_at < ?)
                AND (refresh_token_expires_at IS NULL OR refresh_token_expires_at < ?)""")
                .params(userId, Timestamp.from(Instant.now().minus(1, ChronoUnit.DAYS)), now, now)
                .update();
    }

    private static String hash(String token) {
        return HASHED + TokenUtil.sha256Hex(token);
    }

    private static OAuth2Authorization withHashedTokens(OAuth2Authorization authorization) {
        OAuth2Authorization.Builder hashed = OAuth2Authorization.from(authorization);
        for (Class<? extends OAuth2Token> type : TOKEN_TYPES) {
            OAuth2Authorization.Token<? extends OAuth2Token> token = authorization.getToken(type);
            // Tokens of an authorization that was read earlier are hashed already.
            if (token != null && !token.getToken().getTokenValue().startsWith(HASHED)) {
                hashed.token(withValue(token.getToken(), hash(token.getToken().getTokenValue())),
                        SessionAuthorizationService::splitScopes);
            }
        }
        return hashed.build();
    }

    /** The token itself has them in one string, but Spring's introspection reads a list. */
    private static void splitScopes(Map<String, Object> metadata) {
        if (metadata.get(OAuth2Authorization.Token.CLAIMS_METADATA_NAME) instanceof Map<?, ?> claims
                && claims.get("scope") instanceof String scope) {
            Map<Object, Object> split = new HashMap<>(claims);
            split.put("scope", new ArrayList<>(List.of(scope.split(" "))));
            metadata.put(OAuth2Authorization.Token.CLAIMS_METADATA_NAME, split);
        }
    }

    /** Spring compares and passes on the token it looked up by, so give that one its real value back. */
    private static OAuth2Authorization withOriginalToken(OAuth2Authorization authorization, String value,
                                                         String storedValue) {
        OAuth2Authorization.Builder original = OAuth2Authorization.from(authorization);
        for (Class<? extends OAuth2Token> type : TOKEN_TYPES) {
            OAuth2Authorization.Token<? extends OAuth2Token> token = authorization.getToken(type);
            if (token != null && token.getToken().getTokenValue().equals(storedValue)) {
                original.token(withValue(token.getToken(), value));
            }
        }
        return original.build();
    }

    private static OAuth2Token withValue(OAuth2Token token, String value) {
        return switch (token) {
            case OAuth2AuthorizationCode code ->
                    new OAuth2AuthorizationCode(value, code.getIssuedAt(), code.getExpiresAt());
            case OAuth2AccessToken access -> new OAuth2AccessToken(
                    access.getTokenType(), value, access.getIssuedAt(), access.getExpiresAt(), access.getScopes());
            case OAuth2RefreshToken refresh ->
                    new OAuth2RefreshToken(value, refresh.getIssuedAt(), refresh.getExpiresAt());
            case OidcIdToken id -> new OidcIdToken(value, id.getIssuedAt(), id.getExpiresAt(), id.getClaims());
            default -> throw new IllegalArgumentException("Not stored: " + token.getClass());
        };
    }
}
