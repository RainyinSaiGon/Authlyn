package com.authlyn.modules.webhook;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.jwt.RsaKeyService;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-webhooks-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "authlyn.webhooks.allow-private-addresses=true",
        // The tests run the worker themselves.
        "authlyn.webhooks.poll-interval=1h"
})
class WebhookIntegrationTest {

    private static final String WEBHOOKS = "/api/admin/webhooks";
    private static final UUID ADMIN = UUID.randomUUID();

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WebhookDeliveryWorker worker;
    @Autowired private RsaKeyService rsaKeyService;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter attemptLimiter;

    private final ObjectMapper json = new ObjectMapper();
    private final List<String> received = Collections.synchronizedList(new ArrayList<>());
    private volatile int answer = 202;
    private HttpServer receiver;
    private String url;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();
        jdbc.update("DELETE FROM webhook_deliveries");
        jdbc.update("DELETE FROM webhooks");
        receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/hooks", exchange -> {
            assertEquals("application/secevent+jwt", exchange.getRequestHeaders().getFirst("Content-Type"));
            received.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.getResponseHeaders().add("Location", "/hooks");
            exchange.sendResponseHeaders(answer, -1);
            exchange.close();
        });
        receiver.start();
        url = "http://127.0.0.1:" + receiver.getAddress().getPort() + "/hooks";
    }

    @AfterEach
    void tearDown() {
        receiver.stop(0);
    }

    @Test
    void testChosenEventsAreSentSignedAndOnlyOnce() throws Exception {
        String id = create("user.*");
        create("role.*");
        String userId = signUp();
        assertEquals(0, received.size());

        worker.deliverDue();
        worker.deliverDue();

        assertEquals(1, received.size());
        SignedJWT token = SignedJWT.parse(received.getFirst());
        assertTrue(token.verify(new RSASSAVerifier(rsaKeyService.getPublicKey())));
        assertEquals("secevent+jwt", token.getHeader().getType().toString());
        assertEquals(List.of(url), token.getJWTClaimsSet().getAudience());
        Map<?, ?> event = (Map<?, ?>) token.getJWTClaimsSet().getJSONObjectClaim("events").get("urn:authlyn:event:user.created");
        assertEquals(userId, event.get("userId"));
        assertEquals(Map.of("method", "password"), event.get("details"));

        call("GET", WEBHOOKS + "/" + id + "/deliveries").andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].id").value(token.getJWTClaimsSet().getJWTID()))
                .andExpect(jsonPath("$.items[0].status").value("delivered"))
                .andExpect(jsonPath("$.items[0].responseStatus").value(202))
                .andExpect(jsonPath("$.items[0].payload.userId").value(userId))
                .andExpect(jsonPath("$.items[0].nextAttemptAt", nullValue()));
        call("GET", WEBHOOKS).andExpect(jsonPath("$[0].lastStatus").value("delivered"))
                .andExpect(jsonPath("$[1].lastStatus", nullValue()));
    }

    @Test
    void testEventTokenIsNotAnAccessToken() throws Exception {
        create("user.*");
        signUp();
        worker.deliverDue();

        mockMvc.perform(request(HttpMethod.GET, "/api/me").header("Authorization", "Bearer " + received.getFirst()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testFailedDeliveryIsRetriedThenGivenUpAndCanBeSentAgain() throws Exception {
        String id = create("user.*");
        signUp();
        answer = 500;
        worker.deliverDue();
        worker.deliverDue();
        assertEquals(1, received.size(), "waits before the next attempt");
        String deliveries = WEBHOOKS + "/" + id + "/deliveries";
        call("GET", deliveries).andExpect(jsonPath("$.items[0].status").value("pending"))
                .andExpect(jsonPath("$.items[0].attempts").value(1))
                .andExpect(jsonPath("$.items[0].responseStatus").value(500));
        String deliveryId = jdbc.queryForObject("SELECT id FROM webhook_deliveries", String.class);
        call("POST", deliveries + "/" + deliveryId + "/resend").andExpect(status().isConflict());

        for (int i = 0; i < WebhookDeliveryWorker.WAITS.size() + 2; i++) {
            jdbc.update("UPDATE webhook_deliveries SET next_attempt_at = created_at WHERE next_attempt_at IS NOT NULL");
            worker.deliverDue();
        }
        assertEquals(1 + WebhookDeliveryWorker.WAITS.size(), received.size());
        call("GET", deliveries).andExpect(jsonPath("$.items[0].status").value("failed"));

        answer = 204;
        call("POST", WEBHOOKS + "/" + UUID.randomUUID() + "/deliveries/" + deliveryId + "/resend").andExpect(status().isNotFound());
        call("POST", deliveries + "/" + deliveryId + "/resend").andExpect(status().isAccepted());
        worker.deliverDue();
        call("GET", deliveries).andExpect(jsonPath("$.items[0].status").value("delivered"));
        assertEquals(1, received.stream().map(WebhookIntegrationTest::tokenId).distinct().count());
    }

    @Test
    void testRedirectsAreNotFollowedAndConnectionProblemsAreNamed() throws Exception {
        String id = create("user.*");
        signUp();
        answer = 302;
        worker.deliverDue();
        assertEquals(1, received.size());

        receiver.stop(0);
        jdbc.update("UPDATE webhook_deliveries SET next_attempt_at = created_at");
        worker.deliverDue();
        call("GET", WEBHOOKS + "/" + id + "/deliveries")
                .andExpect(jsonPath("$.items[0].error").value("connection_failed"))
                .andExpect(jsonPath("$.items[0].responseStatus", nullValue()));
    }

    @Test
    void testPausedWebhookGetsNothingAndTestEventNeedsNoSubscription() throws Exception {
        String id = create("role.*");
        call("POST", WEBHOOKS + "/" + id + "/test").andExpect(status().isAccepted());
        call("PUT", WEBHOOKS + "/" + id, webhook(url, false, "user.*")).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.events", contains("user.*")));
        signUp();
        worker.deliverDue();
        assertEquals(0, received.size());
        call("POST", WEBHOOKS + "/" + id + "/test").andExpect(status().isConflict());

        call("PUT", WEBHOOKS + "/" + id, webhook(url, true, "user.*")).andExpect(status().isOk());
        worker.deliverDue();
        assertEquals(1, received.size());
        assertTrue(SignedJWT.parse(received.getFirst()).getJWTClaimsSet().getJSONObjectClaim("events")
                .containsKey("urn:authlyn:event:webhook.test"));
    }

    @Test
    void testChangesAreAuditedWithTheHostOnly() throws Exception {
        String id = body(call("POST", WEBHOOKS, webhook("https://example.com/hooks?token=secret", true, "user.*"))
                .andExpect(status().isCreated()));
        call("DELETE", WEBHOOKS + "/" + id).andExpect(status().isNoContent());
        call("DELETE", WEBHOOKS + "/" + id).andExpect(status().isNotFound());

        List<String> details = jdbc.queryForList(
                "SELECT CAST(details AS VARCHAR) FROM audit_logs WHERE actor_user_id = ? AND event_type IN ('webhook.created', 'webhook.deleted')",
                String.class, ADMIN);
        assertTrue(details.size() >= 2);
        assertTrue(details.stream().noneMatch(text -> text.contains("secret")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"url\":\"ftp://example.com\",\"events\":[\"user.*\"],\"enabled\":true}",
            "{\"url\":\"https://example.com\",\"events\":[],\"enabled\":true}",
            "{\"url\":\"https://example.com\",\"events\":[\"webhook.*\"],\"enabled\":true}",
            "{\"url\":\"https://example.com\",\"events\":[\"user.*\"]}"})
    void testInvalidWebhooksAreRefused(String body) throws Exception {
        mockMvc.perform(request(HttpMethod.POST, WEBHOOKS).with(admin()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testOnlyAdminsMayUseWebhooksAndTheirNumberIsLimited() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, WEBHOOKS).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_orgs:read"))))
                .andExpect(status().isForbidden());
        for (int i = 0; i < WebhookService.MAX_WEBHOOKS; i++) {
            create("user.*");
        }
        call("POST", WEBHOOKS, webhook(url, true, "user.*")).andExpect(status().isConflict());
    }

    private String create(String events) throws Exception {
        return body(call("POST", WEBHOOKS, webhook(url, true, events)).andExpect(status().isCreated()));
    }

    private static Map<String, Object> webhook(String url, boolean enabled, String events) {
        return Map.of("url", url, "enabled", enabled, "events", List.of(events));
    }

    private String body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private static String tokenId(String token) {
        try {
            return SignedJWT.parse(token).getJWTClaimsSet().getJWTID();
        } catch (java.text.ParseException e) {
            throw new AssertionError(e);
        }
    }

    private String signUp() throws Exception {
        String body = json.writeValueAsString(Map.of("email", UUID.randomUUID() + "@example.com", "password", "SecurePass1!"));
        return json.readTree(mockMvc.perform(request(HttpMethod.POST, "/api/public/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("userId").asText();
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject(ADMIN.toString())).authorities(new SimpleGrantedAuthority("SCOPE_admin"));
    }

    private ResultActions call(String method, String path) throws Exception {
        return call(method, path, Map.of());
    }

    private ResultActions call(String method, String path, Map<String, ?> body) throws Exception {
        return mockMvc.perform(request(HttpMethod.valueOf(method), path).with(admin())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }
}
