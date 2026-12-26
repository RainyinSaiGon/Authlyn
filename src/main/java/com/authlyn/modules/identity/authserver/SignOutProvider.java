package com.authlyn.modules.identity.authserver;

import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationValidator;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.RsaKeyService;

/**
 * Checks an application's request to sign its user out. Spring only knows the newest ID token of an application
 * whose session is still active. Applications often keep their first one, and the user may have signed out
 * elsewhere already, so this goes by the token's signature instead. An expired token is fine: it says who is
 * signing out, it doesn't give access to anything.
 */
@Component
class SignOutProvider implements AuthenticationProvider {

    private final NimbusJwtDecoder idTokens;
    private final RegisteredClientRepository clients;
    private final BrowserSessionService browserSessions;
    private final OidcLogoutAuthenticationValidator redirectUriCheck = new OidcLogoutAuthenticationValidator();

    SignOutProvider(RsaKeyService rsaKeyService, AuthlynJwtProperties properties, RegisteredClientRepository clients,
                    BrowserSessionService browserSessions) {
        this.idTokens = NimbusJwtDecoder.withPublicKey(rsaKeyService.getPublicKey()).build();
        this.idTokens.setJwtValidator(new JwtIssuerValidator(properties.getIssuer()));
        this.clients = clients;
        this.browserSessions = browserSessions;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        OidcLogoutAuthenticationToken request = (OidcLogoutAuthenticationToken) authentication;
        Jwt idToken = decode(request.getIdTokenHint());
        RegisteredClient client = clientOf(idToken);
        if (StringUtils.hasText(request.getClientId()) && !request.getClientId().equals(client.getClientId())) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_REQUEST);
        }
        redirectUriCheck.accept(OidcLogoutAuthenticationContext.with(request).registeredClient(client).build());

        browserSessions.end(UUID.fromString(idToken.getSubject()), UUID.fromString(idToken.getClaimAsString("sid")));
        return new OidcLogoutAuthenticationToken(
                new OidcIdToken(idToken.getTokenValue(), idToken.getIssuedAt(), idToken.getExpiresAt(), idToken.getClaims()),
                (Authentication) request.getPrincipal(), request.getSessionId(), client.getClientId(),
                request.getPostLogoutRedirectUri(), request.getState());
    }

    private Jwt decode(String idTokenHint) {
        try {
            return idTokens.decode(idTokenHint);
        } catch (JwtException e) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_TOKEN);
        }
    }

    /** Access tokens are signed with the same key. Only they have a {@code client_id}. */
    private RegisteredClient clientOf(Jwt idToken) {
        List<String> audience = idToken.getAudience();
        RegisteredClient client = idToken.hasClaim(OAuth2ParameterNames.CLIENT_ID) || audience == null || audience.size() != 1
                ? null : clients.findByClientId(audience.getFirst());
        if (client == null) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_TOKEN);
        }
        return client;
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return OidcLogoutAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
