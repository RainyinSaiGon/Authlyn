package com.authlyn.modules.identity.authserver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcLogoutAuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/** Where the browser goes after an application asked to sign its user out. */
class SignOutResponseHandler implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    private final String frontendUrl;
    private final BrowserSessionService browserSessions;

    SignOutResponseHandler(String frontendUrl, BrowserSessionService browserSessions) {
        this.frontendUrl = frontendUrl;
        this.browserSessions = browserSessions;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        browserSessions.forgetIfEnded(request, response);
        OidcLogoutAuthenticationToken signOut = (OidcLogoutAuthenticationToken) authentication;
        if (!StringUtils.hasText(signOut.getPostLogoutRedirectUri())) {
            response.sendRedirect(frontendUrl + "/oauth/signed-out");
            return;
        }
        // One of the addresses registered for the application.
        UriComponentsBuilder location = UriComponentsBuilder.fromUriString(signOut.getPostLogoutRedirectUri());
        if (StringUtils.hasText(signOut.getState())) {
            location.queryParam(OAuth2ParameterNames.STATE, UriUtils.encode(signOut.getState(), StandardCharsets.UTF_8));
        }
        response.sendRedirect(location.build(true).toUriString());
    }

    /** Never back to the application, because its address could not be trusted. */
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        response.sendRedirect(frontendUrl + "/oauth/error?error=invalid_logout_request");
    }
}
