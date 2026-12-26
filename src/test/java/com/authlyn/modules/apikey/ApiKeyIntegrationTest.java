package com.authlyn.modules.apikey;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-api-keys-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class ApiKeyIntegrationTest {

    private static final String KEYS = "/api/me/api-keys";

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuditLogJpaRepository auditLogs;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter attemptLimiter;

    private final ObjectMapper json = new ObjectMapper();
    private MockMvc mockMvc;
    private String email;
    private UUID userId;
    private String accessToken;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();
        auditLogs.deleteAll();
        email = "maya-" + UUID.randomUUID() + "@example.com";
        JsonNode user = signUp(email);
        userId = UUID.fromString(user.get("userId").asText());
        accessToken = user.get("accessToken").asText();
    }

    @Test
    void testNewKeyIsShownOnceAndStoredHashed() throws Exception {
        JsonNode created = create("CI", List.of("orgs:write", "orgs:read"), 30);
        String key = created.get("key").asText();

        assertTrue(key.matches("ak_[0-9a-f]{48}"), key);
        call("GET", KEYS, accessToken).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("CI"))
                .andExpect(jsonPath("$[0].prefix").value(key.substring(0, 11)))
                .andExpect(jsonPath("$[0].scopes", contains("orgs:read", "orgs:write")))
                .andExpect(jsonPath("$[0].expiresAt").isNotEmpty())
                .andExpect(jsonPath("$[0].lastUsedAt", nullValue()))
                .andExpect(jsonPath("$[0].key").doesNotExist());
        assertEquals(TokenUtil.sha256Hex(key),
                jdbc.queryForObject("SELECT key_hash FROM api_keys WHERE user_id = ?", String.class, userId));
        AuditLogEntity event = auditLogs.findAll().getLast();
        assertEquals("api_key.created", event.getEventType());
        assertEquals(Map.of("name", "CI", "prefix", key.substring(0, 11)), event.getDetails());
        verify(mailService).send(argThat(mail -> mail.templateName().equals("api-key-created") && mail.to().equals(email)));
    }

    @Test
    void testKeyActsAsItsOwnerWithinItsScopes() throws Exception {
        String key = create("Script", List.of("orgs:read"), null).get("key").asText();
        call("POST", "/api/orgs", accessToken, Map.of("name", "Acme", "slug", "acme-" + userId)).andExpect(status().isCreated());

        call("GET", "/api/orgs", key).andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Acme"));
        call("POST", "/api/orgs", key, Map.of("name", "B", "slug", "b-" + userId)).andExpect(status().isForbidden());
        call("GET", KEYS, accessToken).andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty());

        String writer = create("Writer", List.of("orgs:write"), null).get("key").asText();
        call("POST", "/api/orgs", writer, Map.of("name", "B", "slug", "b-" + userId)).andExpect(status().isCreated());
        call("GET", "/api/orgs", writer).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @CsvSource({"GET,/api/me", "GET,/api/me/api-keys", "POST,/api/me/api-keys", "POST,/api/auth/logout-all",
            "GET,/api/auth/sessions", "GET,/api/auth/mfa", "GET,/api/admin/stats"})
    void testKeyCannotTouchTheAccountOrTheAdminConsole(String method, String path) throws Exception {
        jdbc.update("UPDATE users SET platform_role = 'admin' WHERE id = ?", userId);
        String key = create("Script", List.of("orgs:read", "orgs:write"), null).get("key").asText();

        call(method, path, key).andExpect(status().isForbidden());
    }

    @Test
    void testRevokedKeyStopsWorkingAtOnce() throws Exception {
        JsonNode created = create("Script", List.of("orgs:read"), null);
        String key = created.get("key").asText();
        String path = KEYS + "/" + created.get("apiKey").get("id").asText();
        String stranger = signUp("stranger-" + UUID.randomUUID() + "@example.com").get("accessToken").asText();

        call("DELETE", path, stranger).andExpect(status().isNotFound());
        call("GET", "/api/orgs", key).andExpect(status().isOk());
        call("DELETE", path, accessToken).andExpect(status().isNoContent());

        call("GET", "/api/orgs", key).andExpect(status().isUnauthorized());
        call("DELETE", path, accessToken).andExpect(status().isNotFound());
        call("GET", KEYS, accessToken).andExpect(jsonPath("$", hasSize(0)));
        assertEquals(1, auditLogs.findAll().stream().filter(e -> e.getEventType().equals("api_key.revoked")).count());
    }

    @Test
    void testExpiredUnknownAndOrphanedKeysAreRefused() throws Exception {
        String key = create("Script", List.of("orgs:read"), 1).get("key").asText();
        call("GET", "/api/orgs", key).andExpect(status().isOk());
        call("GET", "/api/orgs", "ak_" + "0".repeat(48)).andExpect(status().isUnauthorized());

        jdbc.update("UPDATE users SET deleted_at = CURRENT_TIMESTAMP WHERE id = ?", userId);
        call("GET", "/api/orgs", key).andExpect(status().isUnauthorized());
        jdbc.update("UPDATE users SET deleted_at = NULL WHERE id = ?", userId);
        jdbc.update("UPDATE api_keys SET expires_at = DATEADD('MINUTE', -1, CURRENT_TIMESTAMP) WHERE user_id = ?", userId);
        call("GET", "/api/orgs", key).andExpect(status().isUnauthorized());
        // Still listed, so its owner can see why.
        call("GET", KEYS, accessToken).andExpect(jsonPath("$", hasSize(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\" \",\"scopes\":[\"orgs:read\"]}", "{\"name\":\"a\",\"scopes\":[]}", "{\"name\":\"a\"}",
            "{\"name\":\"a\",\"scopes\":[\"admin\"]}", "{\"name\":\"a\",\"scopes\":[null]}",
            "{\"name\":\"a\",\"scopes\":[\"orgs:read\"],\"expiresInDays\":0}",
            "{\"name\":\"a\",\"scopes\":[\"orgs:read\"],\"expiresInDays\":366}"})
    void testInvalidRequestsAreRefused(String body) throws Exception {
        mockMvc.perform(request(HttpMethod.POST, KEYS).contentType(MediaType.APPLICATION_JSON).content(body)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)).andExpect(status().isBadRequest());
        assertFalse(jdbc.queryForObject("SELECT COUNT(*) FROM api_keys WHERE user_id = ?", Long.class, userId) > 0);
    }

    @Test
    void testNumberOfKeysIsLimited() throws Exception {
        for (int i = 0; i < ApiKeyService.MAX_KEYS; i++) {
            create("Key " + i, List.of("orgs:read"), null);
        }
        call("POST", KEYS, accessToken, Map.of("name", "One more", "scopes", List.of("orgs:read")))
                .andExpect(status().isConflict());
    }

    @Test
    void testAdminListsAndRevokesEveryonesKeys() throws Exception {
        JsonNode created = create("Script", List.of("orgs:read"), null);
        String key = created.get("key").asText();
        String path = "/api/admin/api-keys/" + created.get("apiKey").get("id").asText();
        String adminEmail = "admin-" + UUID.randomUUID() + "@example.com";
        UUID adminId = UUID.fromString(signUp(adminEmail).get("userId").asText());
        jdbc.update("UPDATE users SET platform_role = 'admin' WHERE id = ?", adminId);
        String admin = body(mockMvc.perform(request(HttpMethod.POST, "/api/public/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", adminEmail, "password", "SecurePass1!"))))
                .andExpect(status().isOk())).get("accessToken").asText();

        call("GET", "/api/admin/api-keys", accessToken).andExpect(status().isForbidden());
        call("DELETE", path, accessToken).andExpect(status().isForbidden());
        call("GET", "/api/admin/api-keys?size=1", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Script"))
                .andExpect(jsonPath("$.items[0].prefix").value(key.substring(0, 11)))
                .andExpect(jsonPath("$.items[0].userId").value(userId.toString()))
                .andExpect(jsonPath("$.items[0].email").value(email));

        call("DELETE", path, admin).andExpect(status().isNoContent());
        call("DELETE", path, admin).andExpect(status().isNoContent());
        call("DELETE", "/api/admin/api-keys/" + UUID.randomUUID(), admin).andExpect(status().isNotFound());
        call("GET", "/api/orgs", key).andExpect(status().isUnauthorized());
        call("GET", "/api/admin/api-keys?size=100", admin)
                .andExpect(jsonPath("$.items[?(@.userId == '" + userId + "')]", hasSize(0)));

        List<AuditLogEntity> events = auditLogs.findAll().stream()
                .filter(e -> e.getEventType().equals("api_key.admin_revoked")).toList();
        assertEquals(1, events.size());
        assertEquals(adminId, events.getFirst().getActorUserId());
        assertEquals(userId, events.getFirst().getTargetUserId());
        call("GET", "/api/auth/security-events", accessToken)
                .andExpect(jsonPath("$[?(@.eventType == 'api_key.admin_revoked')]", hasSize(1)));
    }

    private JsonNode create(String name, List<String> scopes, Integer days) throws Exception {
        Map<String, Object> body = days == null ? Map.of("name", name, "scopes", scopes)
                : Map.of("name", name, "scopes", scopes, "expiresInDays", days);
        return body(call("POST", KEYS, accessToken, body).andExpect(status().isCreated()));
    }

    private JsonNode signUp(String address) throws Exception {
        return body(mockMvc.perform(request(HttpMethod.POST, "/api/public/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", address, "password", "SecurePass1!"))))
                .andExpect(status().isCreated()));
    }

    private ResultActions call(String method, String path, String token) throws Exception {
        return call(method, path, token, Map.of());
    }

    private ResultActions call(String method, String path, String token, Map<String, ?> body) throws Exception {
        return mockMvc.perform(request(HttpMethod.valueOf(method), path)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
