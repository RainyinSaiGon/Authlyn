package com.authlyn.modules.identity.authserver;

import java.util.function.Consumer;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationException;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** What Authlyn checks at the authorization endpoint on top of Spring's own checks. */
@Component
class AuthorizeRequestRules {

    private static final Consumer<OAuth2AuthorizationCodeRequestAuthenticationContext> SPRING_CHECKS =
            new OAuth2AuthorizationCodeRequestAuthenticationValidator();

    private final SignedInUser.Lookup signedInUsers;
    private final OAuth2AuthorizationService authorizations;

    AuthorizeRequestRules(SignedInUser.Lookup signedInUsers, OAuth2AuthorizationService authorizations) {
        this.signedInUsers = signedInUsers;
        this.authorizations = authorizations;
    }

    void applyTo(OAuth2AuthorizationCodeRequestAuthenticationProvider provider) {
        provider.setAuthenticationValidator(this::check);
        provider.setAuthorizationConsentRequired(AuthorizeRequestRules::needsConsent);
    }

    void applyTo(OAuth2AuthorizationConsentAuthenticationProvider provider) {
        provider.setAuthorizationConsentCustomizer(this::stopIfDeclined);
    }

    private void check(OAuth2AuthorizationCodeRequestAuthenticationContext context) {
        OAuth2AuthorizationCodeRequestAuthenticationToken request = context.getAuthentication();
        if (!StringUtils.hasText(request.getRedirectUri())) {
            throw refuse(OAuth2ErrorCodes.INVALID_REQUEST, "redirect_uri is required", request);
        }
        SPRING_CHECKS.accept(context);
        // From here on the redirect URI is a registered one.
        if (request.getScopes().isEmpty()) {
            throw refuse(OAuth2ErrorCodes.INVALID_SCOPE, "scope is required", request);
        }
        if (request.getScopes().contains(ApplicationTokenGenerator.ADMIN_SCOPE)
                && request.getPrincipal() instanceof UsernamePasswordAuthenticationToken user
                && !signedInUsers.get(user).isPlatformAdmin()) {
            throw refuse(OAuth2ErrorCodes.INVALID_SCOPE, "The user is not a platform admin", request);
        }
    }

    /**
     * Everyone is asked once per application, and again for new scopes or {@code prompt=consent}. Spring's own
     * rule never asks when {@code openid} is all an application wants, but that already tells it who the user is.
     */
    private static boolean needsConsent(OAuth2AuthorizationCodeRequestAuthenticationContext context) {
        OAuth2AuthorizationRequest request = context.getAuthorizationRequest();
        if (!context.getRegisteredClient().getClientSettings().isRequireAuthorizationConsent()) {
            return false;
        }
        if (request.getAdditionalParameters().get("prompt") instanceof String prompt && prompt.contains("consent")) {
            return true;
        }
        OAuth2AuthorizationConsent given = context.getAuthorizationConsent();
        return given == null || !given.getScopes().containsAll(request.getScopes());
    }

    /**
     * The permission page sends no scopes when the user declines. Spring would still continue with whatever
     * the user allowed on an earlier visit.
     */
    private void stopIfDeclined(OAuth2AuthorizationConsentAuthenticationContext context) {
        OAuth2AuthorizationConsentAuthenticationToken answer = context.getAuthentication();
        if (!answer.getScopes().isEmpty()) {
            return;
        }
        authorizations.remove(context.getAuthorization());
        OAuth2AuthorizationRequest request = context.getAuthorizationRequest();
        throw refuse(OAuth2ErrorCodes.ACCESS_DENIED, "The user declined",
                new OAuth2AuthorizationCodeRequestAuthenticationToken(answer.getAuthorizationUri(),
                        answer.getClientId(), (Authentication) answer.getPrincipal(), request.getRedirectUri(),
                        request.getState(), request.getScopes(), null));
    }

    private static OAuth2AuthorizationCodeRequestAuthenticationException refuse(
            String errorCode, String description, OAuth2AuthorizationCodeRequestAuthenticationToken request) {
        return new OAuth2AuthorizationCodeRequestAuthenticationException(
                new OAuth2Error(errorCode, description, null), request);
    }
}
