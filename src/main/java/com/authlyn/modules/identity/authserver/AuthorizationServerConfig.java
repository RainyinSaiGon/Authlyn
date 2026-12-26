package com.authlyn.modules.identity.authserver;

import java.security.Principal;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationServerMetadataClaimNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationConsentAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.oidc.authentication.OidcUserInfoAuthenticationContext;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2AuthorizationCodeAuthenticationConverter;
import org.springframework.security.oauth2.server.authorization.web.authentication.OAuth2RefreshTokenAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.JwtSessionStateValidator;
import com.authlyn.shared.security.jwt.RsaKeyService;
import com.authlyn.shared.security.state.RedisSessionStateService;

/**
 * Switches on the authorization server's endpoints. They have a filter chain of their own, ahead of the one in
 * {@code SecurityConfig}; the paths listed here are all it answers, so the endpoints of Spring Authorization
 * Server that Authlyn doesn't offer yet (revocation, introspection, logout) stay unreachable.
 */
@Configuration
public class AuthorizationServerConfig {

    private static final String AUTHORIZE_PATH = "/oauth2/authorize";
    private static final String TOKEN_PATH = "/oauth2/token";
    private static final String USER_INFO_PATH = "/userinfo";
    private static final String[] DISCOVERY_PATHS =
            {"/.well-known/openid-configuration", "/.well-known/oauth-authorization-server"};
    static final RequestMatcher AUTHORIZE = PathPatternRequestMatcher.pathPattern(AUTHORIZE_PATH);
    private static final RequestMatcher TOKEN = PathPatternRequestMatcher.pathPattern(TOKEN_PATH);

    /** What an application in the browser calls from its own origin. */
    public static final List<String> PATHS_FOR_ANY_ORIGIN = List.of(TOKEN_PATH, USER_INFO_PATH,
            DISCOVERY_PATHS[0], DISCOVERY_PATHS[1], "/.well-known/jwks.json");

    private static final List<String> SCOPES = List.of(
            "openid", "profile", "email", "offline_access", "orgs:read", "orgs:write", "admin");

    /** Left out of the discovery documents. */
    private static final Set<String> NOT_OFFERED = Set.of(
            OAuth2AuthorizationServerMetadataClaimNames.REVOCATION_ENDPOINT,
            OAuth2AuthorizationServerMetadataClaimNames.REVOCATION_ENDPOINT_AUTH_METHODS_SUPPORTED,
            OAuth2AuthorizationServerMetadataClaimNames.INTROSPECTION_ENDPOINT,
            OAuth2AuthorizationServerMetadataClaimNames.INTROSPECTION_ENDPOINT_AUTH_METHODS_SUPPORTED,
            OAuth2AuthorizationServerMetadataClaimNames.TLS_CLIENT_CERTIFICATE_BOUND_ACCESS_TOKENS,
            OAuth2AuthorizationServerMetadataClaimNames.DPOP_SIGNING_ALG_VALUES_SUPPORTED,
            "end_session_endpoint");

    @Bean
    @Order(1)
    SecurityFilterChain authorizationServerFilterChain(HttpSecurity http,
                                                       RegisteredClientRepository clients,
                                                       BrowserSessionService browserSessions,
                                                       AuthorizeRequestRules rules,
                                                       SignedInUser.Lookup signedInUsers,
                                                       RsaKeyService rsaKeyService,
                                                       AuthlynJwtProperties properties,
                                                       RedisSessionStateService sessionStateService,
                                                       @Value("${authlyn.web.frontend-url}") String frontendUrl) {
        AuthorizeErrorHandler errorHandler = new AuthorizeErrorHandler(frontendUrl);
        PublicClientRefreshAuthentication publicClientRefresh = new PublicClientRefreshAuthentication(clients);

        http
                .securityMatchers(matchers -> matchers
                        .requestMatchers(AUTHORIZE_PATH, TOKEN_PATH, USER_INFO_PATH)
                        .requestMatchers(DISCOVERY_PATHS))
                .cors(Customizer.withDefaults())
                // CSRF tokens: Spring exempts only the protocol endpoints. The one that uses a cookie is the permission
                // form, which carries a one-time state, and other sites can't send that cookie (SameSite=Lax).
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterAfter(new BrowserSessionFilter(browserSessions), SecurityContextHolderFilter.class)
                .oauth2AuthorizationServer(server -> server
                        .authorizationServerMetadataEndpoint(metadata -> metadata
                                .authorizationServerMetadataCustomizer(builder -> builder
                                        .grantTypes(AuthorizationServerConfig::setGrantTypes)
                                        .tokenEndpointAuthenticationMethods(AuthorizationServerConfig::setClientMethods)
                                        .scopes(AuthorizationServerConfig::setScopes)
                                        .claims(claims -> claims.keySet().removeAll(NOT_OFFERED))))
                        .oidc(oidc -> oidc
                                .providerConfigurationEndpoint(metadata -> metadata
                                        .providerConfigurationCustomizer(builder -> builder
                                                .grantTypes(AuthorizationServerConfig::setGrantTypes)
                                                .tokenEndpointAuthenticationMethods(
                                                        AuthorizationServerConfig::setClientMethods)
                                                .scopes(AuthorizationServerConfig::setScopes)
                                                .claims(claims -> claims.keySet().removeAll(NOT_OFFERED))))
                                .userInfoEndpoint(userInfo -> userInfo
                                        .userInfoMapper(context -> userInfo(context, signedInUsers))))
                        .clientAuthentication(client -> client
                                .authenticationConverter(publicClientRefresh)
                                .authenticationProvider(publicClientRefresh))
                        .authorizationEndpoint(authorize -> authorize
                                .consentPage(frontendUrl + "/oauth/consent")
                                .errorResponseHandler(errorHandler)
                                .authenticationProviders(providers -> providers.forEach(provider -> {
                                    if (provider instanceof OAuth2AuthorizationCodeRequestAuthenticationProvider p) {
                                        rules.applyTo(p);
                                    } else if (provider instanceof OAuth2AuthorizationConsentAuthenticationProvider p) {
                                        rules.applyTo(p);
                                    }
                                })))
                        // Anything else is refused as unsupported_grant_type.
                        .tokenEndpoint(token -> token.accessTokenRequestConverters(converters -> converters.removeIf(
                                converter -> !(converter instanceof OAuth2AuthorizationCodeAuthenticationConverter)
                                        && !(converter instanceof OAuth2RefreshTokenAuthenticationConverter)))))
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> jwt
                        .decoder(userInfoTokenDecoder(rsaKeyService, properties, sessionStateService))))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(DISCOVERY_PATHS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        entryPoint(new SignInEntryPoint(frontendUrl, errorHandler))));
        return http.build();
    }

    @Bean
    AuthorizationServerSettings authorizationServerSettings(AuthlynJwtProperties properties) {
        return AuthorizationServerSettings.builder()
                .issuer(properties.getIssuer())
                .jwkSetEndpoint(properties.getJwksPath())
                .build();
    }

    @Bean
    OAuth2AuthorizationConsentService authorizationConsentService(JdbcOperations jdbcOperations,
                                                                  RegisteredClientRepository clients) {
        return new JdbcOAuth2AuthorizationConsentService(jdbcOperations, clients);
    }

    /**
     * Unlike the decoder for Authlyn's API, it takes tokens for any audience: every application may ask who its
     * user is. Spring then checks that the token is one it issued to an application, with the openid scope.
     */
    private static JwtDecoder userInfoTokenDecoder(RsaKeyService rsaKeyService, AuthlynJwtProperties properties,
                                                   RedisSessionStateService sessionStateService) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(rsaKeyService.getPublicKey()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.getIssuer()),
                new JwtSessionStateValidator(sessionStateService)));
        return decoder;
    }

    private static OidcUserInfo userInfo(OidcUserInfoAuthenticationContext context, SignedInUser.Lookup signedInUsers) {
        SignedInUser signedIn = signedInUsers.get(
                context.getAuthorization().getAttribute(Principal.class.getName()));
        OidcUserInfo.Builder userInfo = OidcUserInfo.builder().subject(signedIn.user().getId().toString());
        ApplicationTokenGenerator.profileClaims(signedIn.user(), context.getAccessToken().getScopes())
                .forEach(userInfo::claim);
        return userInfo.build();
    }

    private static AuthenticationEntryPoint entryPoint(SignInEntryPoint signIn) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            if (AUTHORIZE.matches(request)) {
                signIn.commence(request, response, exception);
            } else if (TOKEN.matches(request)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"invalid_client\"}");
            } else {
                bearer.commence(request, response, exception);
            }
        };
    }

    private static void setGrantTypes(List<String> grantTypes) {
        grantTypes.clear();
        grantTypes.add(AuthorizationGrantType.AUTHORIZATION_CODE.getValue());
        grantTypes.add(AuthorizationGrantType.REFRESH_TOKEN.getValue());
    }

    private static void setClientMethods(List<String> methods) {
        methods.clear();
        methods.add(ClientAuthenticationMethod.CLIENT_SECRET_BASIC.getValue());
        methods.add(ClientAuthenticationMethod.CLIENT_SECRET_POST.getValue());
        methods.add(ClientAuthenticationMethod.NONE.getValue());
    }

    private static void setScopes(List<String> scopes) {
        scopes.clear();
        scopes.addAll(SCOPES);
    }
}
