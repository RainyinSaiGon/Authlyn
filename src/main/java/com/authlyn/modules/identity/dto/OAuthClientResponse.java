package com.authlyn.modules.identity.dto;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.security.oauth2.core.AuthorizationGrantType;

import com.authlyn.modules.identity.domain.OAuthClient;
import com.authlyn.modules.identity.domain.OAuthClientType;

/** An application as admins see it. It never says anything about the secret. */
public record OAuthClientResponse(
        String clientId,
        String name,
        OAuthClientType type,
        List<String> redirectUris,
        List<String> postLogoutRedirectUris,
        List<String> grantTypes,
        List<String> allowedScopes,
        List<String> audiences,
        boolean firstParty,
        boolean enabled,
        String logoUri,
        String homepageUri,
        Instant createdAt) {

    public static OAuthClientResponse of(OAuthClient client) {
        var registration = client.registration();
        return new OAuthClientResponse(registration.getClientId(), registration.getClientName(), client.type(),
                sorted(registration.getRedirectUris()), sorted(registration.getPostLogoutRedirectUris()),
                sorted(registration.getAuthorizationGrantTypes().stream().map(AuthorizationGrantType::getValue).toList()),
                sorted(registration.getScopes()), sorted(client.audiences()), client.firstParty(), client.enabled(),
                client.logoUri(), client.homepageUri(), registration.getClientIdIssuedAt());
    }

    private static List<String> sorted(Collection<String> values) {
        return values.stream().sorted().toList();
    }
}
