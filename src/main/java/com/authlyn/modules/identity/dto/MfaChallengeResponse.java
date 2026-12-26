package com.authlyn.modules.identity.dto;

import java.time.Instant;

/** Sent with 202: the sign-in goes on with this token and a code. */
public record MfaChallengeResponse(String mfaToken, Instant expiresAt) implements SignInResponse {}
