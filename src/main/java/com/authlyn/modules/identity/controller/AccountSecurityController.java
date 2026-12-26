package com.authlyn.modules.identity.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.identity.dto.PasswordChangeRequest;
import com.authlyn.modules.identity.dto.SecurityEventResponse;
import com.authlyn.modules.identity.service.PasswordChangeService;
import com.authlyn.modules.identity.service.SecurityEventService;

import jakarta.validation.Valid;

@RestController
public class AccountSecurityController {

    private final PasswordChangeService passwordChangeService;
    private final SecurityEventService securityEventService;

    public AccountSecurityController(PasswordChangeService passwordChangeService,
                                     SecurityEventService securityEventService) {
        this.passwordChangeService = passwordChangeService;
        this.securityEventService = securityEventService;
    }

    @PostMapping("/api/auth/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PasswordChangeRequest request) {
        passwordChangeService.change(UUID.fromString(jwt.getSubject()),
                UUID.fromString(jwt.getClaimAsString("sid")), request);
    }

    @GetMapping("/api/auth/security-events")
    public List<SecurityEventResponse> securityEvents(@AuthenticationPrincipal Jwt jwt) {
        return securityEventService.newest(UUID.fromString(jwt.getSubject()));
    }
}
