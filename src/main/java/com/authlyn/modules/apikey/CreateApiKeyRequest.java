package com.authlyn.modules.apikey;

import java.util.Set;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code expiresInDays} may be null, for a key that never expires. */
public record CreateApiKeyRequest(
        @NotBlank @Size(max = 120) String name,
        @NotEmpty Set<@NotNull @Pattern(regexp = "orgs:read|orgs:write") String> scopes,
        @Min(1) @Max(365) Integer expiresInDays
) {}
