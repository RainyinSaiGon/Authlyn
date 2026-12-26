package com.authlyn.modules.identity.authserver;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/oauth/authorizations")
public class AuthorizedApplicationController {

    private final AuthorizedApplicationService authorizedApplications;

    public AuthorizedApplicationController(AuthorizedApplicationService authorizedApplications) {
        this.authorizedApplications = authorizedApplications;
    }

    @GetMapping
    public List<AuthorizedApplicationResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return authorizedApplications.list(UUID.fromString(jwt.getSubject()));
    }

    @DeleteMapping("/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable String clientId) {
        authorizedApplications.withdraw(UUID.fromString(jwt.getSubject()), clientId);
    }
}
