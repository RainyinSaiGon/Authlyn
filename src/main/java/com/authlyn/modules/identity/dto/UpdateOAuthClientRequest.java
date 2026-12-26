package com.authlyn.modules.identity.dto;

import java.util.List;
import java.util.Set;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A field that is left out stays as it is. An empty {@code logoUri} or {@code homepageUri} removes it. */
public record UpdateOAuthClientRequest(
        @Size(max = 100) @Pattern(regexp = "(?s).*\\S.*") String name,
        @Size(max = 20) List<@NotNull @Size(max = 2000) String> redirectUris,
        @Size(max = 20) List<@NotNull @Size(max = 2000) String> postLogoutRedirectUris,
        Set<@NotNull String> allowedScopes,
        Boolean enabled,
        @Size(max = 2000) String logoUri,
        @Size(max = 2000) String homepageUri) {
}
