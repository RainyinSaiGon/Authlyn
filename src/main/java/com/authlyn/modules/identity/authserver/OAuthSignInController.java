package com.authlyn.modules.identity.authserver;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.authlyn.modules.identity.dto.LoginRequest;
import com.authlyn.modules.identity.dto.MfaChallengeRequest;
import com.authlyn.modules.identity.dto.MfaChallengeResponse;

/** What the sign-in and permission pages need (api-endpoints.md sections 7.9 and 7.10). */
@RestController
public class OAuthSignInController {

    private final BrowserSessionService browserSessions;
    private final ConsentDetailsService consentDetails;

    public OAuthSignInController(BrowserSessionService browserSessions, ConsentDetailsService consentDetails) {
        this.browserSessions = browserSessions;
        this.consentDetails = consentDetails;
    }

    @PostMapping("/api/public/auth/browser-session")
    public ResponseEntity<MfaChallengeResponse> signIn(@Valid @RequestBody LoginRequest credentials,
                                                       HttpServletRequest request, HttpServletResponse response) {
        return browserSessions.signIn(credentials, request, response)
                .map(challenge -> ResponseEntity.accepted().body(challenge))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/public/auth/browser-session/mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void completeMfa(@Valid @RequestBody MfaChallengeRequest answer, HttpServletRequest request,
                            HttpServletResponse response) {
        browserSessions.completeMfa(answer, request, response);
    }

    @DeleteMapping("/api/public/auth/browser-session")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOut(HttpServletRequest request, HttpServletResponse response) {
        browserSessions.signOut(request, response);
    }

    @GetMapping("/api/public/oauth/consent-details")
    public ConsentDetailsResponse consentDetails(@RequestParam("client_id") String clientId,
                                                 @RequestParam String scope, HttpServletRequest request) {
        return consentDetails.get(clientId, scope, browserSessions.current(request));
    }
}
