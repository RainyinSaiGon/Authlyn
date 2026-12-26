package com.authlyn.modules.identity.dto;

/** {@code clientSecret} is shown this once, and is null for a public client. */
public record RegisteredOAuthClientResponse(OAuthClientResponse client, String clientSecret) {
}
