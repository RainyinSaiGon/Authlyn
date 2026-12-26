package com.authlyn.modules.admin.controller;

import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.admin.dto.AdminSettingsResponse;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

/** Settings come from the environment, so they only change with a restart and can't be edited here. */
@RestController
@RequestMapping("/api/admin/settings")
@PreAuthorize("hasAuthority('SCOPE_admin')")
public class AdminSettingsController {

    private final AdminSettingsResponse settings;

    AdminSettingsController(AuthlynJwtProperties jwt,
                            Optional<InMemoryClientRegistrationRepository> signInProviders,
                            @Value("${authlyn.web.frontend-url}") String frontendUrl,
                            @Value("${authlyn.web.allowed-origins}") List<String> allowedOrigins,
                            @Value("${authlyn.security.trusted-proxy-cidrs:}") List<String> trustedProxies,
                            @Value("${authlyn.security.mfa-encryption-key:}") String mfaKey,
                            @Value("${authlyn.mail.enabled:false}") boolean mailEnabled,
                            @Value("${authlyn.mail.from}") String mailFrom,
                            @Value("${spring.ai.openai.api-key:}") String assistantKey) {
        this.settings = new AdminSettingsResponse(
                jwt.getIssuer(), frontendUrl, allowedOrigins, trustedProxies,
                signInProviders.map(AdminSettingsController::ids).orElse(List.of()),
                StringUtils.hasText(mfaKey),
                mailEnabled ? mailFrom : null,
                !StringUtils.hasText(jwt.getPrivateKey()) && !StringUtils.hasText(jwt.getPrivateKeyPath()),
                StringUtils.hasText(assistantKey),
                jwt.getAccessTokenMinutes(), jwt.getRefreshTokenDays(), jwt.getPasswordResetTokenMinutes(),
                jwt.getEmailVerificationTokenHours());
    }

    private static List<String> ids(Iterable<ClientRegistration> providers) {
        return StreamSupport.stream(providers.spliterator(), false)
                .map(ClientRegistration::getRegistrationId).sorted().toList();
    }

    @GetMapping
    public AdminSettingsResponse settings() {
        return settings;
    }
}
