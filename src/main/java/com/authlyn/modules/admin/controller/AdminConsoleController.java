package com.authlyn.modules.admin.controller;

import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.admin.dto.AdminApiKeyResponse;
import com.authlyn.modules.admin.dto.AdminPageResponse;
import com.authlyn.modules.admin.dto.AdminSessionResponse;
import com.authlyn.modules.admin.dto.AdminStatsResponse;
import com.authlyn.modules.admin.dto.AdminUserDetailResponse;
import com.authlyn.modules.admin.dto.AdminUserSummaryResponse;
import com.authlyn.modules.admin.service.AdminConsoleService;
import com.authlyn.modules.identity.domain.PlatformRole;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('SCOPE_admin')")
public class AdminConsoleController {

    private final AdminConsoleService adminConsoleService;

    public AdminConsoleController(AdminConsoleService adminConsoleService) {
        this.adminConsoleService = adminConsoleService;
    }

    @GetMapping("/stats")
    public AdminStatsResponse stats(@RequestParam(defaultValue = "30") @Min(1) @Max(90) int days) {
        return adminConsoleService.stats(days);
    }

    @GetMapping("/users")
    public AdminPageResponse<AdminUserSummaryResponse> listUsers(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @Pattern(regexp = "user|admin") String role,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        PlatformRole platformRole = role == null ? null : PlatformRole.valueOf(role.toUpperCase(Locale.ROOT));
        return adminConsoleService.listUsers(q, platformRole, page, size);
    }

    @GetMapping("/users/{userId}")
    public AdminUserDetailResponse getUser(@PathVariable UUID userId) {
        return adminConsoleService.getUser(userId);
    }

    @DeleteMapping("/users/{userId}/mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void turnOffTwoStepSignIn(@PathVariable UUID userId, @AuthenticationPrincipal Jwt jwt) {
        adminConsoleService.turnOffTwoStepSignIn(UUID.fromString(jwt.getSubject()), userId);
    }

    @GetMapping("/sessions")
    public AdminPageResponse<AdminSessionResponse> listSessions(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminConsoleService.listActiveSessions(page, size);
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeSession(@PathVariable UUID sessionId, @AuthenticationPrincipal Jwt jwt) {
        adminConsoleService.revokeSession(UUID.fromString(jwt.getSubject()), sessionId);
    }

    @GetMapping("/api-keys")
    public AdminPageResponse<AdminApiKeyResponse> listApiKeys(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return adminConsoleService.listApiKeys(page, size);
    }

    @DeleteMapping("/api-keys/{keyId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeApiKey(@PathVariable UUID keyId, @AuthenticationPrincipal Jwt jwt) {
        adminConsoleService.revokeApiKey(UUID.fromString(jwt.getSubject()), keyId);
    }
}
