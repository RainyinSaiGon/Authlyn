package com.authlyn.modules.identity.dto;

import java.util.List;
import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.authlyn.modules.identity.domain.OAuthClientType;

/** Rules that need more than one field, or parsing, are in {@code OAuthClientService}. */
public record RegisterOAuthClientRequest(
        @NotNull @Pattern(regexp = "[a-z0-9][a-z0-9._-]{2,63}") String clientId,
        @NotBlank @Size(max = 100) String name,
        @NotNull OAuthClientType type,
        @Size(max = 20) List<@NotNull @Size(max = 2000) String> redirectUris,
        @Size(max = 20) List<@NotNull @Size(max = 2000) String> postLogoutRedirectUris,
        @NotEmpty Set<@NotNull String> grantTypes,
        Set<@NotNull String> allowedScopes,
        @Size(max = 20) Set<@NotNull @Pattern(regexp = "[A-Za-z0-9:/._-]{1,200}") String> audiences,
        Boolean firstParty,
        @Size(max = 2000) String logoUri,
        @Size(max = 2000) String homepageUri) {

    public RegisterOAuthClientRequest {
        redirectUris = redirectUris == null ? List.of() : redirectUris;
        postLogoutRedirectUris = postLogoutRedirectUris == null ? List.of() : postLogoutRedirectUris;
        allowedScopes = allowedScopes == null ? Set.of() : allowedScopes;
        audiences = audiences == null ? Set.of() : audiences;
        firstParty = firstParty != null && firstParty;
    }
}
