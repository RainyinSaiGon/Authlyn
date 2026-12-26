package com.authlyn.modules.identity.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.modules.identity.domain.EmailVerificationTokenEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.EmailVerificationTokenJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.TokenUtil;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-verify-it;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "authlyn.jwt.allow-ephemeral-key=true"
})
class EmailVerificationIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private UserJpaRepository users;
    @Autowired private EmailVerificationTokenJpaRepository tokens;
    @Autowired private AuditLogJpaRepository auditLogs;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter loginAttemptLimiter;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<MailMessage> sent = new ArrayList<>();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        auditLogs.deleteAll();
        tokens.deleteAll();
        doAnswer(invocation -> sent.add(invocation.getArgument(0))).when(mailService).send(any());
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void testTheLinkFromSignupVerifiesTheEmailOnce() throws Exception {
        Account maya = signUp();
        assertEquals(maya.email(), sent.getFirst().to());
        expectVerified(maya, false);

        verify(maya, linkToken(0)).andExpect(status().isNoContent());
        verify(maya, linkToken(0)).andExpect(status().isNoContent());

        expectVerified(maya, true);
        assertEquals(1, auditLogs.findAll().stream().filter(e -> e.getEventType().equals("user.email_verified")).count());
        assertEquals(0, tokens.count());

        resend(maya).andExpect(status().isNoContent());
        assertEquals(1, sent.size());
    }

    @Test
    void testOpeningTheLinkTwiceAtOnceVerifiesOnce() throws Exception {
        Account maya = signUp();
        Callable<Integer> open = () -> verify(maya, linkToken(0)).andReturn().getResponse().getStatus();
        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            for (Future<Integer> status : executor.invokeAll(Collections.nCopies(4, open))) {
                assertEquals(204, status.get());
            }
        }
        assertEquals(1, auditLogs.findAll().stream().filter(e -> e.getEventType().equals("user.email_verified")).count());
    }

    @Test
    void testALinkOnlyWorksForTheAccountItWasSentTo() throws Exception {
        Account maya = signUp();
        Account other = signUp();

        verify(other, linkToken(0)).andExpect(status().isBadRequest());
        mockMvc.perform(verifyRequest(linkToken(0))).andExpect(status().isUnauthorized());

        expectVerified(maya, false);
        expectVerified(other, false);
    }

    @Test
    void testExpiredAndUnknownLinksAreRejected() throws Exception {
        Account maya = signUp();
        Instant now = Instant.now();
        tokens.save(new EmailVerificationTokenEntity(maya.id(), TokenUtil.sha256Hex("expired"),
                now.minus(Duration.ofHours(25)), now.minus(Duration.ofHours(1))));

        verify(maya, "expired").andExpect(status().isBadRequest());
        verify(maya, "unknown").andExpect(status().isBadRequest());
        verify(maya, " ").andExpect(status().isBadRequest());
        expectVerified(maya, false);
    }

    @Test
    void testResendIsLimitedPerMinuteAndPerDay() throws Exception {
        Account maya = signUp();
        resend(maya).andExpect(status().isTooManyRequests());

        tokens.deleteAll();
        issuedMinutesAgo(maya, 2);
        resend(maya).andExpect(status().isNoContent());
        assertEquals(2, sent.size());
        verify(maya, linkToken(1)).andExpect(status().isNoContent());

        Account busy = signUp();
        tokens.deleteAll();
        for (int hours = 1; hours <= 5; hours++) {
            issuedMinutesAgo(busy, hours * 60);
        }
        resend(busy).andExpect(status().isTooManyRequests());
    }

    @Test
    void testResendNeedsAnEmailAddress() throws Exception {
        Account maya = signUp();
        UserEntity user = users.findById(maya.id()).orElseThrow();
        user.setEmail("");
        users.save(user);
        resend(maya).andExpect(status().isBadRequest());
        users.delete(user);
    }

    private void issuedMinutesAgo(Account account, int minutes) {
        Instant issuedAt = Instant.now().minus(Duration.ofMinutes(minutes));
        tokens.save(new EmailVerificationTokenEntity(account.id(), TokenUtil.generateOpaqueToken(), issuedAt,
                issuedAt.plus(Duration.ofHours(24))));
    }

    private Account signUp() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        JsonNode body = objectMapper.readTree(mockMvc.perform(post("/api/public/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "password", "SecurePass1!"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return new Account(UUID.fromString(body.get("userId").asText()), email, body.get("accessToken").asText());
    }

    private String linkToken(int index) {
        return (String) sent.get(index).variables().get("token");
    }

    private MockHttpServletRequestBuilder verifyRequest(String token) throws Exception {
        return post("/api/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token)));
    }

    private ResultActions verify(Account account, String token) throws Exception {
        return mockMvc.perform(verifyRequest(token).header(HttpHeaders.AUTHORIZATION, account.bearer()));
    }

    private ResultActions resend(Account account) throws Exception {
        return mockMvc.perform(post("/api/auth/verify-email/resend").header(HttpHeaders.AUTHORIZATION, account.bearer()));
    }

    private void expectVerified(Account account, boolean verified) throws Exception {
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, account.bearer()))
                .andExpect(jsonPath("$.emailVerified").value(verified));
    }

    private record Account(UUID id, String email, String accessToken) {
        String bearer() {
            return "Bearer " + accessToken;
        }
    }
}
