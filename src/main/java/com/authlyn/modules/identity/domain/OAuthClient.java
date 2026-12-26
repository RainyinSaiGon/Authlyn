package com.authlyn.modules.identity.domain;

import java.util.Set;

import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

/**
 * An application that can use Authlyn for sign-in: Spring Authorization Server's record of it, and
 * what only Authlyn knows. {@code registration} holds the hashed secret, so never return it from an API.
 */
public record OAuthClient(
        RegisteredClient registration,
        boolean firstParty,
        boolean enabled,
        Set<String> audiences,
        String logoUri,
        String homepageUri) {

    public OAuthClientType type() {
        return registration.getClientAuthenticationMethods().contains(ClientAuthenticationMethod.NONE)
                ? OAuthClientType.PUBLIC
                : OAuthClientType.CONFIDENTIAL;
    }
}
