package com.authlyn.modules.identity.authserver;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.OAuthClientRepository;
import com.authlyn.shared.security.TokenUtil;

/** The access, ID and refresh tokens that applications get (oidc-authorization-server.md section 7). */
@Component
class ApplicationTokenGenerator implements OAuth2TokenGenerator<OAuth2Token> {

    static final String ADMIN_SCOPE = "admin";
    static final String OFFLINE_ACCESS_SCOPE = "offline_access";

    private final JwtGenerator jwtGenerator;
    private final SignedInUser.Lookup signedInUsers;
    private final OAuthClientRepository clients;

    ApplicationTokenGenerator(JwtEncoder jwtEncoder, SignedInUser.Lookup signedInUsers, OAuthClientRepository clients) {
        this.jwtGenerator = new JwtGenerator(jwtEncoder);
        this.jwtGenerator.setJwtCustomizer(this::addClaims);
        this.signedInUsers = signedInUsers;
        this.clients = clients;
    }

    @Override
    public OAuth2Token generate(OAuth2TokenContext context) {
        return OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())
                ? refreshToken(context)
                : jwtGenerator.generate(context);
    }

    /** Only with {@code offline_access}, and never valid for longer than the user's session. */
    private OAuth2RefreshToken refreshToken(OAuth2TokenContext context) {
        // Not the context's scopes: a refresh may ask for fewer, for that one access token.
        if (!context.getAuthorization().getAuthorizedScopes().contains(OFFLINE_ACCESS_SCOPE)) {
            return null;
        }
        Instant now = Instant.now();
        Instant expiresAt = now.plus(context.getRegisteredClient().getTokenSettings().getRefreshTokenTimeToLive());
        Instant sessionEnd = signedInUsers.get(context.getPrincipal()).session().getExpiresAt();
        return new OAuth2RefreshToken(TokenUtil.generateOpaqueToken(), now,
                expiresAt.isBefore(sessionEnd) ? expiresAt : sessionEnd);
    }

    private void addClaims(JwtEncodingContext context) {
        if (AuthorizationGrantType.CLIENT_CREDENTIALS.equals(context.getAuthorizationGrantType())) {
            // The service acts for itself: Spring makes it the subject, and there is no user or session.
            addAudience(context.getClaims(), context.getRegisteredClient().getClientId());
            context.getClaims().claims(claims -> claims.remove(OAuth2ParameterNames.SCOPE));
            return;
        }
        SignedInUser signedIn = signedInUsers.get(context.getPrincipal());
        Set<String> scopes = context.getAuthorizedScopes();
        // Both can have changed since the user signed in.
        if (!context.getRegisteredClient().getScopes().containsAll(scopes)
                || scopes.contains(ADMIN_SCOPE) && !signedIn.isPlatformAdmin()) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_SCOPE);
        }

        JwtClaimsSet.Builder claims = context.getClaims();
        claims.claim("sid", signedIn.session().getId().toString());
        List<String> methods = methodsOf(signedIn.session());
        if (!methods.isEmpty()) {
            claims.claim("amr", methods);
        }
        if (OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
            String clientId = context.getRegisteredClient().getClientId();
            addAudience(claims, clientId);
            claims.claim(OAuth2ParameterNames.SCOPE, String.join(" ", new TreeSet<>(scopes)));
        } else {
            claims.claim(IdTokenClaimNames.AUTH_TIME, Date.from(signedIn.session().getCreatedAt()));
            profileClaims(signedIn.user(), scopes).forEach(claims::claim);
        }
    }

    /** How the user signed in, for the {@code amr} claim (RFC 8176). */
    private static List<String> methodsOf(SessionEntity session) {
        List<String> methods = new ArrayList<>();
        if (session.getSignInMethod() != null) {
            methods.add(session.getSignInMethod().value());
        }
        if (session.isMultiFactor()) {
            methods.add("mfa");
        }
        return methods;
    }

    private void addAudience(JwtClaimsSet.Builder claims, String clientId) {
        claims.audience(new ArrayList<>(clients.findByClientId(clientId).orElseThrow().audiences()));
        claims.claim(OAuth2ParameterNames.CLIENT_ID, clientId);
    }

    /** What the ID token and {@code /userinfo} say about the user. Authlyn has no picture, locale or time zone. */
    static Map<String, Object> profileClaims(UserEntity user, Set<String> scopes) {
        Map<String, Object> claims = new LinkedHashMap<>();
        if (scopes.contains(OidcScopes.EMAIL) && StringUtils.hasText(user.getEmail())) {
            claims.put("email", user.getEmail());
            claims.put("email_verified", user.isEmailVerified());
        }
        if (scopes.contains(OidcScopes.PROFILE) && StringUtils.hasText(user.getDisplayName())) {
            claims.put("name", user.getDisplayName());
        }
        return claims;
    }
}
