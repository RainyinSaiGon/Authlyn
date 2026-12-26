package com.authlyn.modules.identity.mfa;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.modules.identity.domain.SignInMethod;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.TotpFactorJpaRepository;
import com.authlyn.modules.identity.service.OAuthLoginCodeService;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-mfa-it;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "authlyn.jwt.allow-ephemeral-key=true",
        "authlyn.security.mfa-encryption-key=MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE="
})
class MfaIntegrationTest {

    private static final String PASSWORD = "SecurePass1!";

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SessionJpaRepository sessions;
    @Autowired private TotpFactorJpaRepository factors;
    @Autowired private AuditLogJpaRepository auditLogs;
    @Autowired private TotpSecretCipher cipher;
    @Autowired private OAuthLoginCodeService loginCodes;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter attemptLimiter;

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, String> redis = new ConcurrentHashMap<>();
    private MockMvc mockMvc;
    private String email;
    private UUID userId;
    private String accessToken;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(values);
        doAnswer(call -> redis.put(call.getArgument(0), call.getArgument(1)))
                .when(values).set(anyString(), anyString(), any(Duration.class));
        when(values.get(anyString())).thenAnswer(call -> redis.get(call.<String>getArgument(0)));
        when(values.getAndDelete(anyString())).thenAnswer(call -> redis.remove(call.<String>getArgument(0)));
        auditLogs.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();

        email = "maya-" + UUID.randomUUID() + "@example.com";
        JsonNode signedUp = body(send(post("/api/public/auth/signup"),
                Map.of("email", email, "password", PASSWORD)).andExpect(status().isCreated()));
        userId = UUID.fromString(signedUp.get("userId").asText());
        accessToken = signedUp.get("accessToken").asText();
    }

    // ----- Turning it on -----

    @Test
    void testTurnsOnOnlyAfterTheAppShowsTheRightCode() throws Exception {
        mfa("").andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.enabled").value(false));

        JsonNode enrollment = body(enroll(PASSWORD).andExpect(status().isOk()));
        assertEquals("otpauth://totp/Authlyn:" + email.replace("@", "%40") + "?secret=" + enrollment.get("secret").asText()
                + "&issuer=Authlyn&algorithm=SHA1&digits=6&period=30", enrollment.get("otpauthUri").asText());
        assertEquals(Totp.base32(secret()), enrollment.get("secret").asText());
        assertFalse(factors.findById(userId).orElseThrow().getEncryptedSecret().contains(enrollment.get("secret").asText()));
        login().andExpect(status().isOk());

        account("/totp/confirm", wrongCode()).andExpect(status().isForbidden());
        login().andExpect(status().isOk());

        List<String> codes = codes(account("/totp/confirm", appCode()).andExpect(status().isOk()));
        assertEquals(8, codes.stream().distinct().filter(code -> code.matches("([a-z2-7]{4}-){3}[a-z2-7]{4}")).count());
        mfa("").andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.recoveryCodesLeft").value(8));
        login().andExpect(status().isAccepted());
        verify(mailService).send(argThat(mail -> mail.templateName().equals("mfa-enabled") && mail.to().equals(email)));
        assertEquals(1, audited("mfa.totp_enrolled"));
    }

    @Test
    void testNeedsThePasswordAndNeverReplacesAnAppInUse() throws Exception {
        enroll("wrong").andExpect(status().isForbidden());
        send(signedIn(post("/api/auth/mfa/totp/enroll")), Map.of()).andExpect(status().isForbidden());
        account("/totp/confirm", "123456").andExpect(status().isConflict());

        turnOn();
        enroll(PASSWORD).andExpect(status().isConflict());
        account("/totp/confirm", appCode()).andExpect(status().isConflict());
        mockMvc.perform(get("/api/auth/mfa")).andExpect(status().isUnauthorized());
    }

    // ----- Signing in -----

    @Test
    void testSignsInWithACodeThatWorksOnce() throws Exception {
        turnOn();
        long before = sessions.count();
        String token = challenge(login());
        assertEquals(before, sessions.count());
        assertTrue(redis.keySet().stream().noneMatch(key -> key.contains(token)));

        answer(token, wrongCode()).andExpect(status().isForbidden());
        String code = appCode();
        JsonNode tokens = body(answer(token, code).andExpect(status().isOk()));

        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("accessToken").asText()))
                .andExpect(status().isOk());
        assertTrue(sessions.findById(UUID.fromString(tokens.get("sessionId").asText())).orElseThrow().isMultiFactor());
        answer(token, code).andExpect(status().isUnauthorized());
        answer(challenge(login()), code).andExpect(status().isForbidden());
    }

    @Test
    void testSignsInWithARecoveryCodeThatWorksOnce() throws Exception {
        List<String> codes = turnOn();

        answer(challenge(login()), codes.getFirst().toUpperCase().replace('-', ' ')).andExpect(status().isOk());

        answer(challenge(login()), codes.getFirst()).andExpect(status().isForbidden());
        mfa("").andExpect(jsonPath("$.recoveryCodesLeft").value(7));
        verify(mailService).send(argThat(mail -> mail.templateName().equals("recovery-code-used")
                && "7".equals(mail.variables().get("left"))));
        assertEquals(1, audited("mfa.recovery_code_used"));
    }

    @Test
    void testAFailedSignInDoesNotUseUpTheCode() throws Exception {
        List<String> codes = turnOn();

        answer("unknown", codes.getFirst()).andExpect(status().isUnauthorized());

        answer(challenge(login()), codes.getFirst()).andExpect(status().isOk());
    }

    @Test
    void testLimitsGuessesPerUserAcrossSignIns() throws Exception {
        turnOn();
        when(attemptLimiter.isBlocked("mfa:" + userId)).thenReturn(true);

        answer(challenge(login()), appCode()).andExpect(status().isTooManyRequests());
        account("/totp/disable", appCode()).andExpect(status().isTooManyRequests());
    }

    @Test
    void testAsksForTheSecondStepOnTheWayToAnApplicationAndAfterASocialLogin() throws Exception {
        turnOn();
        Map<String, String> credentials = Map.of("email", email, "password", PASSWORD);

        String token = challenge(send(post("/api/public/auth/browser-session"), credentials)
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)));
        send(post("/api/public/auth/browser-session/mfa"), Map.of("mfaToken", token, "code", appCode()))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("AUTHLYN_AS=")));

        String social = challenge(send(post("/api/public/auth/oauth/exchange"),
                Map.of("code", loginCodes.issueCodeForSecondStep(userId))));
        JsonNode tokens = body(answer(social, appCode()).andExpect(status().isOk()));
        assertEquals(SignInMethod.FEDERATED,
                sessions.findById(UUID.fromString(tokens.get("sessionId").asText())).orElseThrow().getSignInMethod());
    }

    // ----- Turning it off -----

    @Test
    void testTurnsOffWithACodeOnly() throws Exception {
        List<String> codes = turnOn();
        String pending = challenge(login());
        account("/totp/disable", wrongCode()).andExpect(status().isForbidden());

        account("/totp/disable", codes.getFirst()).andExpect(status().isNoContent());

        login().andExpect(status().isOk());
        answer(pending, codes.get(1)).andExpect(status().isUnauthorized());
        mfa("").andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.recoveryCodesLeft").value(0));
        account("/totp/disable", "123456").andExpect(status().isConflict());
        verify(mailService).send(argThat(mail -> mail.templateName().equals("mfa-disabled")));
    }

    @Test
    void testNewRecoveryCodesReplaceTheOldOnes() throws Exception {
        List<String> old = turnOn();

        List<String> replaced = codes(account("/recovery-codes", appCode()).andExpect(status().isOk()));

        answer(challenge(login()), old.getFirst()).andExpect(status().isForbidden());
        answer(challenge(login()), replaced.getFirst()).andExpect(status().isOk());
    }

    // ----- Helpers -----

    private List<String> turnOn() throws Exception {
        enroll(PASSWORD).andExpect(status().isOk());
        return codes(account("/totp/confirm", appCode()).andExpect(status().isOk()));
    }

    private byte[] secret() {
        return cipher.decrypt(factors.findById(userId).orElseThrow().getEncryptedSecret());
    }

    /** The code the app shows now, as if the one used before was long ago. */
    private String appCode() {
        jdbc.update("UPDATE mfa_totp_factors SET last_used_step = NULL WHERE user_id = ?", userId);
        return Totp.codeAt(secret(), Totp.stepAt(Instant.now()));
    }

    private String wrongCode() {
        return Totp.codeAt(secret(), Totp.stepAt(Instant.now()) + 1000);
    }

    private long audited(String eventType) {
        return auditLogs.findAll().stream().filter(event -> eventType.equals(event.getEventType())).count();
    }

    private ResultActions login() throws Exception {
        return send(post("/api/public/auth/login"), Map.of("email", email, "password", PASSWORD));
    }

    private String challenge(ResultActions result) throws Exception {
        JsonNode body = body(result.andExpect(status().isAccepted()).andExpect(jsonPath("$.accessToken").doesNotExist()));
        return body.get("mfaToken").asText();
    }

    private ResultActions answer(String token, String code) throws Exception {
        return send(post("/api/public/auth/mfa/challenge"), Map.of("mfaToken", token, "code", code));
    }

    private ResultActions mfa(String path) throws Exception {
        return mockMvc.perform(signedIn(get("/api/auth/mfa" + path))).andExpect(status().isOk());
    }

    private ResultActions enroll(String password) throws Exception {
        return send(signedIn(post("/api/auth/mfa/totp/enroll")), Map.of("password", password));
    }

    private ResultActions account(String path, String code) throws Exception {
        return send(signedIn(post("/api/auth/mfa" + path)), Map.of("code", code));
    }

    private MockHttpServletRequestBuilder signedIn(MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Map<String, String> body) throws Exception {
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private List<String> codes(ResultActions result) throws Exception {
        List<String> codes = new ArrayList<>();
        body(result).get("recoveryCodes").forEach(code -> codes.add(code.asText()));
        return codes;
    }
}
