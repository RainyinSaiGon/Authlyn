package com.authlyn.modules.admin.dto;

import java.util.List;

/** How this deployment is configured. Never put a secret in here, only whether it is set. */
public record AdminSettingsResponse(
        String issuer,
        String frontendUrl,
        List<String> allowedOrigins,
        List<String> trustedProxies,
        List<String> signInProviders,
        boolean twoStepSignIn,
        /** The sender of emails, or null when no email is sent. */
        String emailFrom,
        boolean temporarySigningKey,
        boolean assistant,
        long accessTokenMinutes,
        long refreshTokenDays,
        long passwordResetTokenMinutes,
        long emailVerificationTokenHours
) {}
