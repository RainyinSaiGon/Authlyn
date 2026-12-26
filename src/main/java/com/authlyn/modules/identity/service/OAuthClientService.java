package com.authlyn.modules.identity.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.OAuthClient;
import com.authlyn.modules.identity.domain.OAuthClientType;
import com.authlyn.modules.identity.dto.OAuthClientResponse;
import com.authlyn.modules.identity.dto.OAuthClientSecretResponse;
import com.authlyn.modules.identity.dto.RegisterOAuthClientRequest;
import com.authlyn.modules.identity.dto.RegisteredOAuthClientResponse;
import com.authlyn.modules.identity.dto.UpdateOAuthClientRequest;
import com.authlyn.modules.identity.repository.OAuthClientRepository;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.jwt.JwtTokenService;

/** Registers the applications that can use Authlyn for sign-in. Callers must already be platform admins. */
@Service
public class OAuthClientService {

    /**
     * Authlyn's own frontend, and its API: an ID token's audience is the client id, so a client
     * named like the API would get ID tokens that the API accepts.
     */
    private static final Set<String> RESERVED_CLIENT_IDS =
            Set.of(JwtTokenService.OWN_CLIENT_ID, JwtTokenService.API_AUDIENCE);

    private static final String CLIENT_CREDENTIALS = AuthorizationGrantType.CLIENT_CREDENTIALS.getValue();
    private static final String AUTHORIZATION_CODE = AuthorizationGrantType.AUTHORIZATION_CODE.getValue();
    private static final String REFRESH_TOKEN = AuthorizationGrantType.REFRESH_TOKEN.getValue();
    private static final Set<String> GRANT_TYPES = Set.of(AUTHORIZATION_CODE, REFRESH_TOKEN, CLIENT_CREDENTIALS);

    private static final Set<String> SCOPES =
            Set.of("openid", "profile", "email", "offline_access", "orgs:read", "orgs:write", "admin");

    private final OAuthClientRepository clients;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public OAuthClientService(OAuthClientRepository clients, PasswordEncoder passwordEncoder,
                              AuditLogService auditLogService) {
        this.clients = clients;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<OAuthClientResponse> list() {
        return clients.findAll().stream().map(OAuthClientResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public OAuthClientResponse get(String clientId) {
        return OAuthClientResponse.of(clients.findByClientId(clientId).orElseThrow(OAuthClientService::notFound));
    }

    @Transactional
    public RegisteredOAuthClientResponse register(UUID actingAdminId, RegisterOAuthClientRequest request) {
        // A service's tokens have its client id as their subject, where a user's have the user id.
        require(!isUuid(request.clientId()), "A client id must not look like a user id");
        if (RESERVED_CLIENT_IDS.contains(request.clientId()) || clients.findByClientId(request.clientId()).isPresent()) {
            throw clientIdTaken();
        }
        requireValid(request.type(), request.firstParty(), request.grantTypes(), request.allowedScopes(),
                request.redirectUris(), request.postLogoutRedirectUris());
        boolean confidential = request.type() == OAuthClientType.CONFIDENTIAL;
        String secret = confidential ? TokenUtil.generateOpaqueToken() : null;

        RegisteredClient.Builder registration = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(request.clientId())
                .clientIdIssuedAt(Instant.now())
                .clientName(request.name().strip())
                .authorizationGrantTypes(types -> request.grantTypes().forEach(
                        type -> types.add(new AuthorizationGrantType(type))))
                .redirectUris(uris -> uris.addAll(request.redirectUris()))
                .postLogoutRedirectUris(uris -> uris.addAll(request.postLogoutRedirectUris()))
                .scopes(scopes -> scopes.addAll(request.allowedScopes()))
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .requireAuthorizationConsent(!request.firstParty())
                        .build())
                .tokenSettings(TokenSettings.builder().reuseRefreshTokens(false).build());
        if (confidential) {
            registration.clientSecret(passwordEncoder.encode(secret))
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST);
        } else {
            registration.clientAuthenticationMethod(ClientAuthenticationMethod.NONE);
        }

        OAuthClient client = new OAuthClient(registration.build(), request.firstParty(), true, request.audiences(),
                webAddress(request.logoUri()), webAddress(request.homepageUri()));
        try {
            clients.insert(client);
        } catch (DuplicateKeyException registeredMeanwhile) {
            throw clientIdTaken();
        }
        audit(actingAdminId, "oauth_client.created", request.clientId());
        return new RegisteredOAuthClientResponse(OAuthClientResponse.of(client), secret);
    }

    @Transactional
    public OAuthClientResponse update(UUID actingAdminId, String clientId, UpdateOAuthClientRequest request) {
        OAuthClient current = clients.findByClientIdForUpdate(clientId).orElseThrow(OAuthClientService::notFound);

        RegisteredClient.Builder registration = RegisteredClient.from(current.registration());
        if (request.name() != null) {
            registration.clientName(request.name().strip());
        }
        if (request.redirectUris() != null) {
            registration.redirectUris(uris -> replace(uris, request.redirectUris()));
        }
        if (request.postLogoutRedirectUris() != null) {
            registration.postLogoutRedirectUris(uris -> replace(uris, request.postLogoutRedirectUris()));
        }
        if (request.allowedScopes() != null) {
            registration.scopes(scopes -> replace(scopes, request.allowedScopes()));
        }

        RegisteredClient before = current.registration();
        requireValid(current.type(), current.firstParty(),
                before.getAuthorizationGrantTypes().stream().map(AuthorizationGrantType::getValue).toList(),
                request.allowedScopes() == null ? before.getScopes() : request.allowedScopes(),
                request.redirectUris() == null ? before.getRedirectUris() : request.redirectUris(),
                request.postLogoutRedirectUris() == null
                        ? before.getPostLogoutRedirectUris() : request.postLogoutRedirectUris());
        OAuthClient changed = new OAuthClient(registration.build(), current.firstParty(),
                request.enabled() == null ? current.enabled() : request.enabled(), current.audiences(),
                request.logoUri() == null ? current.logoUri() : webAddress(request.logoUri()),
                request.homepageUri() == null ? current.homepageUri() : webAddress(request.homepageUri()));
        clients.update(changed);
        if (changed.enabled() != current.enabled()) {
            audit(actingAdminId, changed.enabled() ? "oauth_client.enabled" : "oauth_client.disabled", clientId);
        }
        if (!OAuthClientResponse.of(changed).equals(OAuthClientResponse.of(withEnabled(current, changed.enabled())))) {
            audit(actingAdminId, "oauth_client.updated", clientId);
        }
        return OAuthClientResponse.of(changed);
    }

    @Transactional
    public OAuthClientSecretResponse rotateSecret(UUID actingAdminId, String clientId) {
        OAuthClient client = clients.findByClientIdForUpdate(clientId).orElseThrow(OAuthClientService::notFound);
        if (client.type() == OAuthClientType.PUBLIC) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A public client has no secret");
        }
        String secret = TokenUtil.generateOpaqueToken();
        clients.update(new OAuthClient(
                RegisteredClient.from(client.registration()).clientSecret(passwordEncoder.encode(secret)).build(),
                client.firstParty(), client.enabled(), client.audiences(), client.logoUri(), client.homepageUri()));
        audit(actingAdminId, "oauth_client.secret_rotated", clientId);
        return new OAuthClientSecretResponse(secret);
    }

    @Transactional
    public void delete(UUID actingAdminId, String clientId) {
        if (!clients.delete(clientId)) {
            throw notFound();
        }
        audit(actingAdminId, "oauth_client.deleted", clientId);
    }

    private static OAuthClient withEnabled(OAuthClient client, boolean enabled) {
        return new OAuthClient(client.registration(), client.firstParty(), enabled, client.audiences(),
                client.logoUri(), client.homepageUri());
    }

    private void audit(UUID actingAdminId, String eventType, String clientId) {
        auditLogService.record(actingAdminId, null, eventType, Map.of("clientId", clientId));
    }

    private static void replace(Set<String> values, Collection<String> replacements) {
        values.clear();
        values.addAll(replacements);
    }

    private static void requireValid(OAuthClientType type, boolean firstParty, Collection<String> grantTypes,
                                     Collection<String> scopes, Collection<String> redirectUris,
                                     Collection<String> postLogoutRedirectUris) {
        require(GRANT_TYPES.containsAll(grantTypes), "Unknown grant type");
        require(SCOPES.containsAll(scopes), "Unknown scope");
        require(type == OAuthClientType.CONFIDENTIAL || !grantTypes.contains(CLIENT_CREDENTIALS),
                "Public clients cannot use client_credentials");
        require(!grantTypes.contains(REFRESH_TOKEN) || grantTypes.contains(AUTHORIZATION_CODE),
                "refresh_token needs authorization_code");
        require(!scopes.contains("offline_access") || grantTypes.contains(REFRESH_TOKEN),
                "offline_access needs refresh_token");
        require(!scopes.contains("admin") || firstParty, "Only first-party clients can have the admin scope");
        // Admin rights belong to a user, and client_credentials tokens have none.
        require(!scopes.contains("admin") || !grantTypes.contains(CLIENT_CREDENTIALS),
                "The admin scope cannot be combined with client_credentials");
        require(!grantTypes.contains(AUTHORIZATION_CODE) || !redirectUris.isEmpty(),
                "authorization_code needs a redirect URI");
        redirectUris.forEach(OAuthClientService::requireSafeUri);
        postLogoutRedirectUris.forEach(OAuthClientService::requireSafeUri);
    }

    private static String webAddress(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        requireSafeUri(value);
        return value;
    }

    /** https, or http on this computer. No comma, because Spring stores lists of URIs comma-separated. */
    private static void requireSafeUri(String value) {
        try {
            URI uri = new URI(value);
            String host = uri.getHost();
            boolean local = "http".equals(uri.getScheme()) && ("localhost".equals(host) || "127.0.0.1".equals(host));
            require(host != null && ("https".equals(uri.getScheme()) || local)
                            && uri.getRawFragment() == null && uri.getRawUserInfo() == null
                            && !value.contains("*") && !value.contains(","),
                    "Not an allowed URI: use https without a fragment, wildcard, comma or user name");
        } catch (URISyntaxException notAUri) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a valid URI", notAUri);
        }
    }

    private static boolean isUuid(String value) {
        return value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    }

    private static void require(boolean valid, String reason) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
        }
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Client not found");
    }

    private static ResponseStatusException clientIdTaken() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "That client id is taken");
    }
}
