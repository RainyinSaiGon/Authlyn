package com.authlyn.modules.identity.controller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the real V8 migration on H2, because these tables have no JPA entities to build them from. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-oauth-clients-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/migration/V8__oauth_clients.sql"
})
class OAuthClientControllerIntegrationTest {

    private static final String CLIENTS = "/api/admin/oauth/clients";
    private static final UUID ADMIN_ID = UUID.randomUUID();

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private AuditLogJpaRepository auditLogs;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM oauth2_registered_client");
        auditLogs.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void testRejectsAnonymousAndOrdinaryUsers() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(get(CLIENTS), get(CLIENTS + "/acme"),
                json(post(CLIENTS), webApp(Map.of())), json(patch(CLIENTS + "/acme"), Map.of()),
                post(CLIENTS + "/acme/secret"), delete(CLIENTS + "/acme"))) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
            mockMvc.perform(request.with(jwt())).andExpect(status().isForbidden());
        }
    }

    @Test
    void testRegistersAPublicClientWithoutASecret() throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of("homepageUri", "https://acme.example"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientSecret").value(nullValue()))
                .andExpect(jsonPath("$.client.clientId").value("acme-web"))
                .andExpect(jsonPath("$.client.type").value("public"))
                .andExpect(jsonPath("$.client.enabled").value(true));

        asAdmin(get(CLIENTS)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Acme"))
                .andExpect(jsonPath("$[0].redirectUris", contains("https://acme.example/callback")))
                .andExpect(jsonPath("$[0].grantTypes", contains("authorization_code", "refresh_token")))
                .andExpect(jsonPath("$[0].audiences", contains("authlyn-api")))
                .andExpect(jsonPath("$[0].homepageUri").value("https://acme.example"));

        RegisteredClient stored = stored("acme-web");
        assertNull(stored.getClientSecret());
        assertTrue(stored.getClientSettings().isRequireProofKey());
        assertTrue(stored.getClientSettings().isRequireAuthorizationConsent());
        assertFalse(stored.getTokenSettings().isReuseRefreshTokens());
        assertEquals(List.of("oauth_client.created"), auditedEvents());
        assertEquals(ADMIN_ID, auditLogs.findAll().getFirst().getActorUserId());
    }

    @Test
    void testShowsAConfidentialClientsSecretOnceAndStoresOnlyItsHash() throws Exception {
        String secret = registerService("billing-job");

        assertTrue(passwordEncoder.matches(secret, stored("billing-job").getClientSecret()));
        String hash = stored("billing-job").getClientSecret();
        for (String path : List.of(CLIENTS, CLIENTS + "/billing-job")) {
            asAdmin(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("ecret"))))
                    .andExpect(content().string(not(containsString(hash))));
        }
    }

    @Test
    void testRotatingTheSecretReplacesTheOldOne() throws Exception {
        String old = registerService("billing-job");

        String next = body(asAdmin(post(CLIENTS + "/billing-job/secret")).andExpect(status().isOk()))
                .get("clientSecret").asText();

        assertTrue(passwordEncoder.matches(next, stored("billing-job").getClientSecret()));
        assertFalse(passwordEncoder.matches(old, stored("billing-job").getClientSecret()));
        assertEquals(List.of("oauth_client.created", "oauth_client.secret_rotated"), auditedEvents());
    }

    @Test
    void testAPublicClientHasNoSecretToRotate() throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of()))).andExpect(status().isCreated());
        asAdmin(post(CLIENTS + "/acme-web/secret")).andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"acme-web", "authlyn-web", "authlyn-api"})
    void testRefusesATakenClientId(String clientId) throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of()))).andExpect(status().isCreated());
        asAdmin(json(post(CLIENTS), webApp(Map.of("clientId", clientId)))).andExpect(status().isConflict());
    }

    @Test
    void testOnlyOneOfSeveralSimultaneousRegistrationsWins() throws Exception {
        Callable<Integer> register = () -> asAdmin(json(post(CLIENTS), webApp(Map.of())))
                .andReturn().getResponse().getStatus();
        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
            for (Future<Integer> status : threads.invokeAll(Collections.nCopies(4, register))) {
                statuses.add(status.get());
            }
        }
        assertEquals(List.of(201, 409, 409, 409), statuses.stream().sorted().toList());
        assertEquals(List.of("oauth_client.created"), auditedEvents());
    }

    static Stream<Arguments> invalidRegistrations() {
        return Stream.of(
                Arguments.of("upper-case client id", Map.of("clientId", "Acme")),
                Arguments.of("client id like a user id", Map.of("clientId", UUID.randomUUID().toString())),
                Arguments.of("blank name", Map.of("name", " ")),
                Arguments.of("unknown type", Map.of("type", "secret")),
                Arguments.of("no grant type", Map.of("grantTypes", List.of())),
                Arguments.of("password grant", Map.of("grantTypes", List.of("password"))),
                Arguments.of("public client_credentials", Map.of("grantTypes", List.of("client_credentials"))),
                Arguments.of("refresh_token alone", Map.of("type", "confidential", "grantTypes", List.of("refresh_token"))),
                Arguments.of("offline_access without refresh_token",
                        Map.of("grantTypes", List.of("authorization_code"), "allowedScopes", List.of("offline_access"))),
                Arguments.of("unknown scope", Map.of("allowedScopes", List.of("everything"))),
                Arguments.of("admin for a third party", Map.of("allowedScopes", List.of("admin"))),
                Arguments.of("admin without a user", Map.of("allowedScopes", List.of("admin"), "firstParty", true,
                        "type", "confidential", "grantTypes", List.of("client_credentials"))),
                Arguments.of("no redirect URI", Map.of("redirectUris", List.of())),
                Arguments.of("http redirect URI", redirect("http://acme.example/callback")),
                Arguments.of("relative redirect URI", redirect("/callback")),
                Arguments.of("script redirect URI", redirect("javascript:alert(1)")),
                Arguments.of("fragment", redirect("https://acme.example/callback#here")),
                Arguments.of("wildcard", redirect("https://acme.example/*")),
                Arguments.of("comma", redirect("https://acme.example/a,https://evil.example/")),
                Arguments.of("user name in URI", redirect("https://acme.example@evil.example/")),
                Arguments.of("local look-alike", redirect("http://localhost.evil.example/")),
                Arguments.of("script homepage", Map.of("homepageUri", "javascript:alert(1)")),
                Arguments.of("comma in audience", Map.of("audiences", List.of("a,b"))));
    }

    private static Map<String, Object> redirect(String uri) {
        return Map.of("redirectUris", List.of(uri));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRegistrations")
    void testRefusesAnInvalidRegistration(String reason, Map<String, Object> changes) throws Exception {
        asAdmin(json(post(CLIENTS), webApp(changes))).andExpect(status().isBadRequest());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM oauth2_registered_client", Integer.class));
        assertEquals(List.of(), auditedEvents());
    }

    @Test
    void testUpdateChangesOnlyWhatWasSent() throws Exception {
        String secret = registerService("billing-job");

        asAdmin(json(patch(CLIENTS + "/billing-job"), Map.of("name", "Billing v2", "logoUri", "https://acme.example/l.png")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Billing v2"))
                .andExpect(jsonPath("$.allowedScopes", contains("orgs:read")));
        asAdmin(json(patch(CLIENTS + "/billing-job"), Map.of("logoUri", "", "allowedScopes", List.of("orgs:write"))))
                .andExpect(jsonPath("$.logoUri").value(nullValue()))
                .andExpect(jsonPath("$.allowedScopes", contains("orgs:write")));

        asAdmin(get(CLIENTS + "/billing-job"))
                .andExpect(jsonPath("$.name").value("Billing v2"))
                .andExpect(jsonPath("$.logoUri").value(nullValue()))
                .andExpect(jsonPath("$.allowedScopes", contains("orgs:write")))
                .andExpect(jsonPath("$.enabled").value(true));
        assertTrue(passwordEncoder.matches(secret, stored("billing-job").getClientSecret()));
    }

    @Test
    void testUpdateAppliesTheRegistrationRules() throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of()))).andExpect(status().isCreated());
        for (Map<String, Object> change : List.<Map<String, Object>>of(Map.of("redirectUris", List.of()),
                Map.of("allowedScopes", List.of("admin")), Map.of("name", " "), redirect("http://acme.example/"))) {
            asAdmin(json(patch(CLIENTS + "/acme-web"), change)).andExpect(status().isBadRequest());
        }
        assertEquals(List.of("oauth_client.created"), auditedEvents());
    }

    @Test
    void testDisablingAndEnablingAreAuditedOnce() throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of()))).andExpect(status().isCreated());
        for (boolean enabled : List.of(false, false, true)) {
            asAdmin(json(patch(CLIENTS + "/acme-web"), Map.of("enabled", enabled)))
                    .andExpect(jsonPath("$.enabled").value(enabled));
        }
        assertEquals(List.of("oauth_client.created", "oauth_client.disabled", "oauth_client.enabled"), auditedEvents());
    }

    @Test
    void testDeleteRemovesTheClientAndItsMetadata() throws Exception {
        asAdmin(json(post(CLIENTS), webApp(Map.of()))).andExpect(status().isCreated());

        asAdmin(delete(CLIENTS + "/acme-web")).andExpect(status().isNoContent());

        asAdmin(get(CLIENTS + "/acme-web")).andExpect(status().isNotFound());
        asAdmin(delete(CLIENTS + "/acme-web")).andExpect(status().isNotFound());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM oauth_client_metadata", Integer.class));
        assertEquals(List.of("oauth_client.created", "oauth_client.deleted"), auditedEvents());
    }

    private String registerService(String clientId) throws Exception {
        return body(asAdmin(json(post(CLIENTS), Map.of("clientId", clientId, "name", "Billing", "type", "confidential",
                "grantTypes", List.of("client_credentials"), "allowedScopes", List.of("orgs:read"))))
                .andExpect(status().isCreated())).get("clientSecret").asText();
    }

    private static Map<String, Object> webApp(Map<String, Object> changes) {
        Map<String, Object> request = new HashMap<>(Map.of("clientId", "acme-web", "name", "Acme", "type", "public",
                "redirectUris", List.of("https://acme.example/callback"),
                "grantTypes", List.of("authorization_code", "refresh_token"),
                "allowedScopes", List.of("openid", "offline_access"),
                "audiences", List.of("authlyn-api")));
        request.putAll(changes);
        return request;
    }

    private RegisteredClient stored(String clientId) {
        return new JdbcRegisteredClientRepository(jdbcTemplate).findByClientId(clientId);
    }

    private List<String> auditedEvents() {
        return auditLogs.findAll().stream().map(AuditLogEntity::getEventType).sorted().toList();
    }

    private ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.with(jwt().jwt(token -> token.subject(ADMIN_ID.toString()))
                .authorities(new SimpleGrantedAuthority("SCOPE_admin"))));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Map<String, Object> body)
            throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
