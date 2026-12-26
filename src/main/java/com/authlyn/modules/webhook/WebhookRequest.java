package com.authlyn.modules.webhook;

import java.util.Set;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code events} are groups of the event types in api-endpoints.md section 6A.8. */
public record WebhookRequest(
        @NotBlank @Size(max = 2000) String url,
        @NotEmpty Set<@NotNull @Pattern(regexp = "(user|session|mfa|api_key|organization|role|oauth|oauth_client)\\.\\*") String> events,
        @NotNull Boolean enabled
) {}
