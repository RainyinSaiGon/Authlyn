package com.authlyn.modules.identity.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.identity.dto.SessionResponse;
import com.authlyn.modules.identity.service.AccountSessionService;

@RestController
public class AccountSessionController {

    private final AccountSessionService accountSessionService;

    public AccountSessionController(AccountSessionService accountSessionService) {
        this.accountSessionService = accountSessionService;
    }

    @GetMapping("/api/auth/sessions")
    public List<SessionResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return accountSessionService.list(userId(jwt), currentSessionId(jwt));
    }

    @DeleteMapping("/api/auth/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID sessionId) {
        accountSessionService.revoke(userId(jwt), sessionId);
    }

    @PostMapping("/api/auth/logout-others")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeOthers(@AuthenticationPrincipal Jwt jwt) {
        accountSessionService.revokeOthers(userId(jwt), currentSessionId(jwt));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static UUID currentSessionId(Jwt jwt) {
        return UUID.fromString(jwt.getClaimAsString("sid"));
    }
}
