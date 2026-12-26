package com.authlyn.modules.identity.controller;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.dto.LoginRequest;
import com.authlyn.modules.identity.dto.LoginResponse;
import com.authlyn.modules.identity.dto.MfaChallengeRequest;
import com.authlyn.modules.identity.dto.MfaChallengeResponse;
import com.authlyn.modules.identity.dto.OAuthCodeExchangeRequest;
import com.authlyn.modules.identity.dto.PasswordResetConfirmRequest;
import com.authlyn.modules.identity.dto.PasswordResetRequest;
import com.authlyn.modules.identity.dto.RefreshRequest;
import com.authlyn.modules.identity.dto.RefreshResponse;
import com.authlyn.modules.identity.dto.SignInResponse;
import com.authlyn.modules.identity.dto.SignupRequest;
import com.authlyn.modules.identity.dto.SignupResponse;
import com.authlyn.modules.identity.dto.VerifyEmailRequest;
import com.authlyn.modules.identity.service.EmailVerificationService;
import com.authlyn.modules.identity.service.LoginService;
import com.authlyn.modules.identity.service.LogoutService;
import com.authlyn.modules.identity.service.OAuthLoginCodeService;
import com.authlyn.modules.identity.service.PasswordResetService;
import com.authlyn.modules.identity.service.RefreshService;
import com.authlyn.modules.identity.service.SignupService;

import jakarta.validation.Valid;

@RestController
public class AuthController {

    private final SignupService signupService;
    private final LoginService loginService;
    private final RefreshService refreshService;
    private final LogoutService logoutService;
    private final PasswordResetService passwordResetService;
    private final OAuthLoginCodeService oauthLoginCodeService;
    private final EmailVerificationService emailVerificationService;

    public AuthController(SignupService signupService,
                          LoginService loginService,
                          RefreshService refreshService,
                          LogoutService logoutService,
                          PasswordResetService passwordResetService,
                          OAuthLoginCodeService oauthLoginCodeService,
                          EmailVerificationService emailVerificationService) {
        this.signupService = signupService;
        this.loginService = loginService;
        this.refreshService = refreshService;
        this.logoutService = logoutService;
        this.passwordResetService = passwordResetService;
        this.oauthLoginCodeService = oauthLoginCodeService;
        this.emailVerificationService = emailVerificationService;
    }

    @PostMapping("/api/public/auth/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public SignupResponse signup(@Valid @RequestBody SignupRequest request,
                                 @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return signupService.signup(request, userAgent);
    }

    @PostMapping("/api/public/auth/login")
    public ResponseEntity<SignInResponse> login(@Valid @RequestBody LoginRequest request,
                                                @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return withStatus(loginService.login(request, userAgent));
    }

    /** The second step of a sign-in that was answered with 202. */
    @PostMapping("/api/public/auth/mfa/challenge")
    public LoginResponse completeMfa(@Valid @RequestBody MfaChallengeRequest request,
                                     @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return loginService.completeMfa(request, userAgent);
    }

    /** Exchanges the one-time code from the social-login redirect for tokens. */
    @PostMapping("/api/public/auth/oauth/exchange")
    public ResponseEntity<SignInResponse> exchangeOAuthCode(@Valid @RequestBody OAuthCodeExchangeRequest request) {
        return withStatus(oauthLoginCodeService.exchange(request.code()));
    }

    private static ResponseEntity<SignInResponse> withStatus(SignInResponse response) {
        return ResponseEntity.status(response instanceof MfaChallengeResponse ? HttpStatus.ACCEPTED : HttpStatus.OK)
                .body(response);
    }

    @PostMapping("/api/public/auth/refresh")
    public RefreshResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return refreshService.rotate(request);
    }

    @PostMapping("/api/public/auth/password-reset/request")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordResetService.requestReset(request);
    }

    @PostMapping("/api/public/auth/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordResetService.confirmReset(request);
    }

    @PostMapping("/api/auth/verify-email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyEmail(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody VerifyEmailRequest request) {
        emailVerificationService.verify(UUID.fromString(jwt.getSubject()), request.token());
    }

    @PostMapping("/api/auth/verify-email/resend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendVerificationEmail(@AuthenticationPrincipal Jwt jwt) {
        emailVerificationService.resend(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@AuthenticationPrincipal Jwt jwt,
                       @RequestBody(required = false) LogoutBody body) {
        UUID userId = UUID.fromString(jwt.getSubject());
        UUID sessionId = body != null && body.sessionId() != null
                ? body.sessionId()
                : resolveCurrentSessionId(jwt);

        if (sessionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Session id is required");
        }

        logoutService.logout(userId, sessionId);
    }

    @PostMapping("/api/auth/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(@AuthenticationPrincipal Jwt jwt) {
        logoutService.logoutAll(UUID.fromString(jwt.getSubject()));
    }

    private UUID resolveCurrentSessionId(Jwt jwt) {
        String sessionClaim = jwt.getClaimAsString("sid");
        if (sessionClaim == null || sessionClaim.isBlank()) {
            return null;
        }
        return UUID.fromString(sessionClaim);
    }

    public record LogoutBody(UUID sessionId) {}
}
