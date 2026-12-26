package com.authlyn.modules.identity.authserver;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import com.authlyn.modules.identity.domain.SessionEntity;

/** Signs in requests to the authorization endpoint from the {@code AUTHLYN_AS} cookie. */
class BrowserSessionFilter extends OncePerRequestFilter {

    private static final Set<String> SIGN_IN_AGAIN = Set.of("login", "select_account");

    private final BrowserSessionService browserSessions;

    BrowserSessionFilter(BrowserSessionService browserSessions) {
        this.browserSessions = browserSessions;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !AuthorizationServerConfig.AUTHORIZE.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        browserSessions.current(request)
                .filter(session -> !mustSignInAgain(request, session))
                .ifPresent(BrowserSessionFilter::authenticate);
        chain.doFilter(request, response);
    }

    /** The name is the user id and the details are the session id. Both are stored with the authorization. */
    private static void authenticate(SessionEntity session) {
        UsernamePasswordAuthenticationToken user = UsernamePasswordAuthenticationToken.authenticated(
                session.getUserId().toString(), null, List.of());
        user.setDetails(session.getId().toString());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(user);
        SecurityContextHolder.setContext(context);
    }

    /** {@link SignInEntryPoint} drops these parameters once it has sent the user to sign in. */
    private static boolean mustSignInAgain(HttpServletRequest request, SessionEntity session) {
        String prompt = request.getParameter("prompt");
        if (prompt != null && Arrays.stream(prompt.split(" ")).anyMatch(SIGN_IN_AGAIN::contains)) {
            return true;
        }
        String maxAge = request.getParameter("max_age");
        return StringUtils.hasText(maxAge) && maxAge.matches("\\d{1,9}")
                && session.getCreatedAt().plus(Duration.ofSeconds(Long.parseLong(maxAge))).isBefore(Instant.now());
    }
}
