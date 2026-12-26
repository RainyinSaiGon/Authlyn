package com.authlyn.modules.identity.authserver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Tells the application what went wrong when its redirect URI has been checked, and otherwise shows the user
 * Authlyn's own error page, so that the endpoint can't be used to send people to an unregistered address.
 */
class AuthorizeErrorHandler implements AuthenticationFailureHandler {

    private final String errorPage;

    AuthorizeErrorHandler(String frontendUrl) {
        this.errorPage = frontendUrl + "/oauth/error";
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        // Spring leaves the redirect URI out of the exception when it, or the client id, is not valid.
        if (exception instanceof OAuth2AuthorizationCodeRequestAuthenticationException failure
                && failure.getAuthorizationCodeRequestAuthentication() != null
                && StringUtils.hasText(failure.getAuthorizationCodeRequestAuthentication().getRedirectUri())) {
            OAuth2AuthorizationCodeRequestAuthenticationToken authorizeRequest =
                    failure.getAuthorizationCodeRequestAuthentication();
            redirect(response, authorizeRequest.getRedirectUri(), failure.getError(), authorizeRequest.getState());
            return;
        }
        OAuth2Error error = exception instanceof OAuth2AuthenticationException failure
                ? failure.getError() : new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR);
        redirect(response, errorPage, error, null);
    }

    private static void redirect(HttpServletResponse response, String uri, OAuth2Error error, String state)
            throws IOException {
        UriComponentsBuilder location = UriComponentsBuilder.fromUriString(uri)
                .queryParam(OAuth2ParameterNames.ERROR, error.getErrorCode());
        addIfPresent(location, OAuth2ParameterNames.ERROR_DESCRIPTION, error.getDescription());
        addIfPresent(location, OAuth2ParameterNames.STATE, state);
        response.sendRedirect(location.build(true).toUriString());
    }

    private static void addIfPresent(UriComponentsBuilder location, String name, String value) {
        if (StringUtils.hasText(value)) {
            location.queryParam(name, UriUtils.encode(value, StandardCharsets.UTF_8));
        }
    }
}
