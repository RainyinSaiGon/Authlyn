package com.authlyn.shared.config;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.authlyn.modules.apikey.ApiKeyDecoder;
import com.authlyn.modules.apikey.ApiKeyService;
import com.authlyn.modules.identity.authserver.AuthorizationServerConfig;
import com.authlyn.shared.ratelimit.LoginRateLimitFilter;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.JwtSessionStateValidator;
import com.authlyn.shared.security.jwt.JwtTokenService;
import com.authlyn.shared.security.jwt.RsaKeyService;
import com.authlyn.shared.security.oauth2.OAuth2LoginSuccessHandler;
import com.authlyn.shared.security.oauth2.ResumableLoginRequestResolver;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            AuthlynJwtProperties properties,
                                            LoginRateLimitFilter loginRateLimitFilter,
                                            OAuth2LoginSuccessHandler oauth2SuccessHandler,
                                            JwtDecoder jwtDecoder,
                                            ApiKeyService apiKeyService,
                                            Optional<ClientRegistrationRepository> clientRegistrationRepository)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .addFilterBefore(loginRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        // The request itself was already checked. Without this, an error from a public endpoint
                        // reaches the caller as 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/public/**").permitAll()
                        .requestMatchers("/oauth2/**", "/login/oauth2/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/info", "/actuator/prometheus",
                                properties.getJwksPath()).permitAll()
                        .requestMatchers("/api/admin/**").hasAuthority("SCOPE_admin")
                        .requestMatchers(HttpMethod.GET, "/api/orgs/**").hasAuthority("SCOPE_orgs:read")
                        .requestMatchers("/api/orgs/**").hasAuthority("SCOPE_orgs:write")
                        // Accounts and everything new: other applications get in only through a scope above.
                        .anyRequest().access(SecurityConfig::isOwnFrontend))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt ->
                        jwt.decoder(new ApiKeyDecoder(apiKeyService, jwtDecoder))));

        // Only wire oauth2Login when at least one provider is registered in application config.
        if (clientRegistrationRepository.isPresent()) {
            http.oauth2Login(oauth2 -> oauth2
                    .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(
                            new ResumableLoginRequestResolver(clientRegistrationRepository.get())))
                    .successHandler(oauth2SuccessHandler));
        }

        return http.build();
    }

    private static AuthorizationDecision isOwnFrontend(Supplier<? extends Authentication> authentication,
                                                       RequestAuthorizationContext request) {
        return new AuthorizationDecision(authentication.get() instanceof JwtAuthenticationToken token
                && JwtTokenService.OWN_CLIENT_ID.equals(token.getToken().getClaimAsString("client_id")));
    }

    @Bean
    JwtEncoder jwtEncoder(RsaKeyService rsaKeyService) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKeyService.getSigningKey())));
    }

    @Bean
    JwtDecoder jwtDecoder(RsaKeyService rsaKeyService,
                          AuthlynJwtProperties properties,
                          RedisSessionStateService sessionStateService) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(rsaKeyService.getPublicKey()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.getIssuer()),
                new JwtAudienceValidator(JwtTokenService.API_AUDIENCE),
                new JwtSessionStateValidator(sessionStateService)));
        return decoder;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${authlyn.web.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        // Applications without a server call these from their own origin. No cookies are involved.
        CorsConfiguration anyOrigin = new CorsConfiguration();
        anyOrigin.setAllowedOrigins(List.of("*"));
        anyOrigin.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        anyOrigin.setAllowedHeaders(List.of("*"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        AuthorizationServerConfig.PATHS_FOR_ANY_ORIGIN.forEach(path -> source.registerCorsConfiguration(path, anyOrigin));
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
