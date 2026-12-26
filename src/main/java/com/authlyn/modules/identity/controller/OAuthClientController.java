package com.authlyn.modules.identity.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.identity.dto.OAuthClientResponse;
import com.authlyn.modules.identity.dto.OAuthClientSecretResponse;
import com.authlyn.modules.identity.dto.RegisterOAuthClientRequest;
import com.authlyn.modules.identity.dto.RegisteredOAuthClientResponse;
import com.authlyn.modules.identity.dto.UpdateOAuthClientRequest;
import com.authlyn.modules.identity.service.OAuthClientService;

/** The applications that can use Authlyn for sign-in (api-endpoints.md section 7.12). */
@RestController
@RequestMapping("/api/admin/oauth/clients")
@PreAuthorize("hasAuthority('SCOPE_admin')")
public class OAuthClientController {

    private final OAuthClientService oauthClientService;

    public OAuthClientController(OAuthClientService oauthClientService) {
        this.oauthClientService = oauthClientService;
    }

    @GetMapping
    public List<OAuthClientResponse> list() {
        return oauthClientService.list();
    }

    @GetMapping("/{clientId}")
    public OAuthClientResponse get(@PathVariable String clientId) {
        return oauthClientService.get(clientId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RegisteredOAuthClientResponse register(@Valid @RequestBody RegisterOAuthClientRequest request,
                                                  @AuthenticationPrincipal Jwt jwt) {
        return oauthClientService.register(adminId(jwt), request);
    }

    @PatchMapping("/{clientId}")
    public OAuthClientResponse update(@PathVariable String clientId, @Valid @RequestBody UpdateOAuthClientRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        return oauthClientService.update(adminId(jwt), clientId, request);
    }

    @PostMapping("/{clientId}/secret")
    public OAuthClientSecretResponse rotateSecret(@PathVariable String clientId, @AuthenticationPrincipal Jwt jwt) {
        return oauthClientService.rotateSecret(adminId(jwt), clientId);
    }

    @DeleteMapping("/{clientId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String clientId, @AuthenticationPrincipal Jwt jwt) {
        oauthClientService.delete(adminId(jwt), clientId);
    }

    private static UUID adminId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
