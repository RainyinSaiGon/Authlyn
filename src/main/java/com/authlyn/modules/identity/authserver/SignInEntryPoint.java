package com.authlyn.modules.identity.authserver;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;

/** Sends someone who isn't signed in to the sign-in page, together with the request to come back to. */
class SignInEntryPoint implements AuthenticationEntryPoint {

    private static final OAuth2Error LOGIN_REQUIRED = new OAuth2Error("login_required");

    private final String frontendUrl;
    private final AuthorizeErrorHandler errorHandler;

    SignInEntryPoint(String frontendUrl, AuthorizeErrorHandler errorHandler) {
        this.frontendUrl = frontendUrl;
        this.errorHandler = errorHandler;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        // Set by Spring's filter once the application, redirect URI, scopes and PKCE challenge are checked.
        // It is missing when the permission page is submitted after the user's session has ended.
        OAuth2AuthorizationCodeRequestAuthenticationToken authorizeRequest =
                (OAuth2AuthorizationCodeRequestAuthenticationToken) request.getAttribute(
                        OAuth2AuthorizationCodeRequestAuthenticationToken.class.getName());
        String prompt = request.getParameter("prompt");
        if (authorizeRequest == null || "none".equals(prompt)) {
            errorHandler.onAuthenticationFailure(request, response,
                    new OAuth2AuthorizationCodeRequestAuthenticationException(LOGIN_REQUIRED, authorizeRequest));
            return;
        }
        response.sendRedirect(frontendUrl + "/auth/sign-in?flow=oauth&request="
                + URLEncoder.encode(withoutSignInAgain(request, prompt), StandardCharsets.UTF_8));
    }

    /** Asking again after the user has just signed in would never end. The rest is passed on unchanged. */
    private static String withoutSignInAgain(HttpServletRequest request, String prompt) {
        String rest = Arrays.stream(request.getQueryString().split("&"))
                .filter(parameter -> !parameter.startsWith("max_age=") && !parameter.startsWith("prompt="))
                .collect(Collectors.joining("&"));
        return prompt != null && prompt.contains("consent") ? rest + "&prompt=consent" : rest;
    }
}
