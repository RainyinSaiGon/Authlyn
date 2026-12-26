package com.authlyn.modules.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The code is from the authenticator app, or a recovery code. */
public record MfaChallengeRequest(@NotBlank @Size(max = 256) String mfaToken, @NotBlank @Size(max = 64) String code) {}
