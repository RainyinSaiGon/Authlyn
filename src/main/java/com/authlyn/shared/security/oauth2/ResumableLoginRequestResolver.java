package com.authlyn.shared.security.oauth2;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.util.StringUtils;

/**
 * Remembers what a social login is for. The sign-in page starts it as
 * {@code /oauth2/authorization/{provider}?request=...} when the user is on their way to another application;
 * {@code request} is the query of the {@code /oauth2/authorize} request to go back to.
 */
public class ResumableLoginRequestResolver implements OAuth2AuthorizationRequestResolver {

    private static final String ATTRIBUTE = ResumableLoginRequestResolver.class.getName();

    private final OAuth2AuthorizationRequestResolver delegate;

    public ResumableLoginRequestResolver(ClientRegistrationRepository providers) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(providers);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return remember(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String provider) {
        return remember(request, delegate.resolve(request, provider));
    }

    /** Every login that starts replaces what an earlier, abandoned one left behind. */
    private static OAuth2AuthorizationRequest remember(HttpServletRequest request, OAuth2AuthorizationRequest login) {
        if (login != null) {
            String authorizeQuery = request.getParameter("request");
            request.getSession().setAttribute(ATTRIBUTE, StringUtils.hasText(authorizeQuery) ? authorizeQuery : null);
        }
        return login;
    }

    /** The query of the request to go back to, or null for a login to Authlyn itself. Works once. */
    static String takeAuthorizeQuery(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        String authorizeQuery = (String) session.getAttribute(ATTRIBUTE);
        session.removeAttribute(ATTRIBUTE);
        return authorizeQuery;
    }
}
