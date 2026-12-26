package com.authlyn.modules.identity.authserver;

import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.SignInMethod;
import com.authlyn.modules.identity.dto.LoginRequest;
import com.authlyn.modules.identity.dto.MfaChallengeRequest;
import com.authlyn.modules.identity.dto.MfaChallengeResponse;
import com.authlyn.modules.identity.mfa.MfaChallengeService;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.service.LoginService;
import com.authlyn.modules.identity.service.LogoutService;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

/**
 * The browser's own sign-in at the authorization server, kept in the {@code AUTHLYN_AS} cookie. Behind it is a
 * normal session, so signing out of that session anywhere ends it, and every token issued from it.
 */
@Service
public class BrowserSessionService {

    static final String COOKIE = "AUTHLYN_AS";

    private final SessionJpaRepository sessions;
    private final LoginService loginService;
    private final LogoutService logoutService;
    private final AuthlynJwtProperties properties;
    private final MfaChallengeService mfaChallenges;

    public BrowserSessionService(SessionJpaRepository sessions, LoginService loginService,
                                 LogoutService logoutService, AuthlynJwtProperties properties,
                                 MfaChallengeService mfaChallenges) {
        this.sessions = sessions;
        this.loginService = loginService;
        this.logoutService = logoutService;
        this.properties = properties;
        this.mfaChallenges = mfaChallenges;
    }

    /** Signs the browser in, or returns the question for the second step when the user turned that on. */
    public Optional<MfaChallengeResponse> signIn(LoginRequest credentials, HttpServletRequest request,
                                                 HttpServletResponse response) {
        UUID userId = loginService.authenticate(credentials).getId();
        if (mfaChallenges.isRequiredFor(userId)) {
            return Optional.of(mfaChallenges.start(userId, SignInMethod.PASSWORD));
        }
        start(userId, SignInMethod.PASSWORD, request, response);
        return Optional.empty();
    }

    /** The second step of {@link #signIn}, or of a social login. */
    @Transactional
    public void completeMfa(MfaChallengeRequest answer, HttpServletRequest request, HttpServletResponse response) {
        MfaChallengeService.Passed passed = mfaChallenges.pass(answer);
        start(passed.user().getId(), passed.firstStep(), true, request, response);
    }

    /** Signs the browser in as a user who has already proved who they are, and needs no second step. */
    public void start(UUID userId, SignInMethod signInMethod, HttpServletRequest request, HttpServletResponse response) {
        start(userId, signInMethod, false, request, response);
    }

    private void start(UUID userId, SignInMethod signInMethod, boolean multiFactor, HttpServletRequest request,
                       HttpServletResponse response) {
        SessionEntity session = SessionEntity.start(userId, request.getHeader(HttpHeaders.USER_AGENT), signInMethod,
                Duration.ofDays(properties.getRefreshTokenDays()));
        session.setMultiFactor(multiFactor);
        // The cookie is a secret of its own, because applications can read the session id in their tokens.
        String token = TokenUtil.generateOpaqueToken();
        session.setBrowserTokenHash(TokenUtil.sha256Hex(token));
        sessions.save(session);
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(token).build().toString());
    }

    @Transactional(readOnly = true)
    public Optional<SessionEntity> current(HttpServletRequest request) {
        return Arrays.stream(Optional.ofNullable(request.getCookies()).orElse(new Cookie[0]))
                .filter(cookie -> COOKIE.equals(cookie.getName()))
                .findFirst()
                .flatMap(cookie -> sessions.findByBrowserTokenHash(TokenUtil.sha256Hex(cookie.getValue())))
                .filter(SessionEntity::isActive);
    }

    public void signOut(HttpServletRequest request, HttpServletResponse response) {
        current(request).ifPresent(session -> logoutService.revokeOwn(session.getUserId(), session.getId()));
        forgetIfEnded(request, response);
    }

    /** Signs a user out of one session, wherever the request comes from. It may have ended already. */
    public void end(UUID userId, UUID sessionId) {
        if (sessions.findById(sessionId).filter(session -> userId.equals(session.getUserId())).isPresent()) {
            logoutService.revokeOwn(userId, sessionId);
        }
    }

    /** Removes the cookie, unless the browser is signed in with another session by now. */
    public void forgetIfEnded(HttpServletRequest request, HttpServletResponse response) {
        if (current(request).isEmpty()) {
            response.addHeader(HttpHeaders.SET_COOKIE, cookie("").maxAge(0).build().toString());
        }
    }

    /** Without a lifetime, so the browser drops it when it closes. */
    private static ResponseCookie.ResponseCookieBuilder cookie(String value) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(true).sameSite("Lax").path("/");
    }
}
