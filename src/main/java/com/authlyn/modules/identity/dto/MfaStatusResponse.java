package com.authlyn.modules.identity.dto;

import java.time.Instant;

/** {@code available} is false when the server has no key to encrypt secrets with. */
public record MfaStatusResponse(boolean available, boolean enabled, Instant enabledAt, long recoveryCodesLeft) {}
