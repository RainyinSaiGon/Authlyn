package com.authlyn.shared.config;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.shared.security.jwt.AuthlynJwtProperties;
import com.authlyn.shared.security.jwt.JwtTokenService;
import com.authlyn.shared.security.state.RedisSessionStateService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Which tokens, all correctly signed by Authlyn, may call which part of its API. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-security-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class SecurityConfigIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private JwtEncoder jwtEncoder;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private AuthlynJwtProperties properties;
    @MockitoBean private RedisSessionStateService redisSessionStateService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void testOwnTokensSayWhatTheyAreFor() {
        Jwt ordinary = jwtDecoder.decode(jwtTokenService.issueAccessToken(UUID.randomUUID(), UUID.randomUUID()));
        assertEquals(List.of("authlyn-api"), ordinary.getAudience());
        assertEquals("authlyn-web", ordinary.getClaimAsString("client_id"));
        assertEquals("orgs:read orgs:write", ordinary.getClaimAsString("scope"));

        Jwt admin = jwtDecoder.decode(
                jwtTokenService.issueAccessToken(UUID.randomUUID(), UUID.randomUUID(), Set.of("admin")));
        assertEquals("admin orgs:read orgs:write", admin.getClaimAsString("scope"));
    }

    @ParameterizedTest
    @CsvSource({"other-api", "authlyn-web", "''"})
    void testRefusesTokensThatAreNotForThisApi(String audience) throws Exception {
        String token = token(audience, "authlyn-web", "admin orgs:read orgs:write");
        for (String path : List.of("/api/me", "/api/orgs/" + UUID.randomUUID(), "/api/admin/stats")) {
            assertEquals(401, statusOf("GET", path, token), path);
        }
    }

    /** An unknown user or organization answers 404 or 403 further in, so only what security decides is checked. */
    @ParameterizedTest
    @CsvSource({
            "GET,/api/me", "PATCH,/api/me/profile", "POST,/api/auth/password", "GET,/api/auth/sessions",
            "POST,/api/auth/logout-all", "GET,/api/admin/stats", "GET,/api/not-built-yet"})
    void testOtherApplicationsCannotTouchTheAccount(String method, String path) throws Exception {
        assertEquals(403, statusOf(method, path, token("authlyn-api", "acme-web", "openid orgs:read orgs:write")));
        assertEquals(403, statusOf(method, path, token("authlyn-api", null, "openid orgs:read orgs:write")));
    }

    @Test
    void testOrganizationPathsNeedTheMatchingScope() throws Exception {
        String roles = "/api/orgs/" + UUID.randomUUID() + "/members/" + UUID.randomUUID() + "/roles/" + UUID.randomUUID();
        String org = "/api/orgs/" + UUID.randomUUID();
        assertRefusedByScope("GET", org, "openid orgs:write", "orgs:read");
        assertRefusedByScope("DELETE", roles, "openid orgs:read", "orgs:write");
        assertRefusedByScope("POST", org + "/roles", "openid orgs:read", "orgs:write");
    }

    private void assertRefusedByScope(String method, String path, String scopes, String needed) throws Exception {
        String refusal = challenge(method, path, token("authlyn-api", "acme-web", scopes));
        assertEquals(true, refusal != null && refusal.contains("insufficient_scope"), method + " " + path);
        assertEquals(null, challenge(method, path, token("authlyn-api", "acme-web", needed)), method + " " + path);
    }

    /** The WWW-Authenticate header, which only the security filters set. */
    private String challenge(String method, String path, String token) throws Exception {
        return mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .contentType("application/json").content("{}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE);
    }

    private int statusOf(String method, String path, String token) throws Exception {
        return mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    private String token(String audience, String clientId, String scope) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(properties.getIssuer()).issuedAt(now).expiresAt(now.plusSeconds(60))
                .subject(UUID.randomUUID().toString()).claim("scope", scope);
        if (!audience.isEmpty()) {
            claims.audience(List.of(audience));
        }
        if (clientId != null) {
            claims.claim("client_id", clientId);
        }
        return jwtEncoder.encode(JwtEncoderParameters.from(claims.build())).getTokenValue();
    }
}
