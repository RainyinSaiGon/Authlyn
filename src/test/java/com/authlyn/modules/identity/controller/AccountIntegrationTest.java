package com.authlyn.modules.identity.controller;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import com.authlyn.modules.identity.domain.IdentityEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.IdentityJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.mail.MailMessage;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-account-it;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "authlyn.jwt.allow-ephemeral-key=true"
})
class AccountIntegrationTest {

    private static final String PASSWORD = "SecurePass1!";

    @Autowired private WebApplicationContext context;
    @Autowired private UserJpaRepository users;
    @Autowired private IdentityJpaRepository identities;
    @Autowired private AuditLogJpaRepository auditLogs;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter loginAttemptLimiter;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Set<UUID> revokedSessions = ConcurrentHashMap.newKeySet();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        auditLogs.deleteAll();
        doAnswer(invocation -> revokedSessions.add(invocation.getArgument(0)))
                .when(redisSessionStateService).revokeSession(any(), any(), any());
        when(redisSessionStateService.isSessionRevoked(any()))
                .thenAnswer(invocation -> revokedSessions.contains(invocation.<UUID>getArgument(0)));
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @Test
    void testUpdateProfileTrimsSavesAndAuditsOnlyRealChanges() throws Exception {
        SignedIn maya = signUp("maya");

        updateName(maya, "  Maya Tran ").andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Maya Tran"));
        updateName(maya, "Maya Tran").andExpect(status().isOk());
        me(maya).andExpect(jsonPath("$.displayName").value("Maya Tran"));
        assertEquals(1, auditCount("user.profile_updated"));

        updateName(maya, " ").andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value(nullValue()));
    }

    @Test
    void testUpdateProfileRejectsMissingOrLongNamesAndSignedOutCallers() throws Exception {
        SignedIn maya = signUp("maya");

        updateName(maya, "x".repeat(121)).andExpect(status().isBadRequest());
        send(maya, patch("/api/me/profile").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/me/profile").contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testMeListsSignInMethodsWithoutProviderInternals() throws Exception {
        SignedIn maya = signUp("maya");
        IdentityEntity github = new IdentityEntity();
        github.setId(UUID.randomUUID());
        github.setUserId(maya.userId());
        github.setProvider("github");
        github.setProviderUserId(UUID.randomUUID().toString());
        github.setProfile("{}");
        github.setCreatedAt(Instant.now());
        identities.save(github);

        me(maya).andExpect(jsonPath("$.hasPassword").value(true))
                .andExpect(jsonPath("$.identities", hasSize(1)))
                .andExpect(jsonPath("$.identities[0].provider").value("github"))
                .andExpect(jsonPath("$.identities[0].email").value(nullValue()))
                .andExpect(jsonPath("$.identities[0].providerUserId").doesNotExist());
    }

    @Test
    void testSessionsListsOnlyTheCallersWithTheCurrentOneFirst() throws Exception {
        SignedIn laptop = signUp("maya");
        SignedIn phone = signIn(laptop.email(), "Phone");
        signUp("other");

        send(laptop, get("/api/auth/sessions")).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(laptop.sessionId().toString()))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[1].id").value(phone.sessionId().toString()))
                .andExpect(jsonPath("$[1].userAgent").value("Phone"))
                .andExpect(jsonPath("$[1].current").value(false));
        mockMvc.perform(get("/api/auth/sessions")).andExpect(status().isUnauthorized());
    }

    @Test
    void testRevokeEndsOneOwnSessionAndIsAuditedOnce() throws Exception {
        SignedIn laptop = signUp("maya");
        SignedIn phone = signIn(laptop.email(), "Phone");

        revoke(laptop, phone.sessionId()).andExpect(status().isNoContent());
        revoke(laptop, phone.sessionId()).andExpect(status().isNoContent());

        me(phone).andExpect(status().isUnauthorized());
        refresh(phone).andExpect(status().isUnauthorized());
        me(laptop).andExpect(status().isOk());
        send(laptop, get("/api/auth/sessions")).andExpect(jsonPath("$", hasSize(1)));
        assertEquals(1, auditCount("session.revoked"));
    }

    @Test
    void testRevokeHidesOtherUsersSessions() throws Exception {
        SignedIn maya = signUp("maya");
        SignedIn other = signUp("other");

        revoke(maya, other.sessionId()).andExpect(status().isNotFound());
        revoke(maya, UUID.randomUUID()).andExpect(status().isNotFound());

        me(other).andExpect(status().isOk());
    }

    @Test
    void testLogoutOthersKeepsTheCurrentSessionAndOtherUsers() throws Exception {
        SignedIn laptop = signUp("maya");
        List<SignedIn> others = List.of(signIn(laptop.email(), "Phone"), signIn(laptop.email(), "Tablet"));
        SignedIn stranger = signUp("other");

        send(laptop, post("/api/auth/logout-others")).andExpect(status().isNoContent());

        me(laptop).andExpect(status().isOk());
        refresh(laptop).andExpect(status().isOk());
        me(stranger).andExpect(status().isOk());
        for (SignedIn other : others) {
            me(other).andExpect(status().isUnauthorized());
            refresh(other).andExpect(status().isUnauthorized());
        }
        assertEquals(2, auditCount("session.revoked"));
    }

    @Test
    void testChangePasswordKeepsThisSessionAndEndsTheOthers() throws Exception {
        SignedIn laptop = signUp("maya");
        SignedIn phone = signIn(laptop.email(), "Phone");

        changePassword(laptop, PASSWORD, "N3w-password!").andExpect(status().isNoContent());

        me(laptop).andExpect(status().isOk());
        refresh(laptop).andExpect(status().isOk());
        me(phone).andExpect(status().isUnauthorized());
        refresh(phone).andExpect(status().isUnauthorized());
        login(laptop.email(), PASSWORD).andExpect(status().isUnauthorized());
        login(laptop.email(), "N3w-password!").andExpect(status().isOk());
        assertEquals(1, auditCount("user.password_changed"));
        verify(mailService).send(argThat(mail -> mail.templateName().equals("password-changed")
                && mail.to().equals(laptop.email())));
    }

    @Test
    void testChangePasswordCancelsUnusedResetLinks() throws Exception {
        SignedIn maya = signUp("maya");
        mockMvc.perform(post("/api/public/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("email", maya.email()).toString()))
                .andExpect(status().isNoContent());
        ArgumentCaptor<MailMessage> mails = ArgumentCaptor.forClass(MailMessage.class);
        verify(mailService, atLeastOnce()).send(mails.capture());
        String resetToken = (String) mails.getValue().variables().get("resetToken");

        changePassword(maya, PASSWORD, "N3w-password!").andExpect(status().isNoContent());

        mockMvc.perform(post("/api/public/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("resetToken", resetToken)
                        .put("newPassword", "An0ther-pass!").toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testChangePasswordRefusesBadRequestsAndChangesNothing() throws Exception {
        SignedIn maya = signUp("maya");
        SignedIn phone = signIn(maya.email(), "Phone");

        changePassword(maya, "Wrong-pass1!", "N3w-password!").andExpect(status().isForbidden());
        changePassword(maya, PASSWORD, "weak").andExpect(status().isBadRequest());
        changePassword(maya, PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        when(loginAttemptLimiter.isBlocked("password-change:" + maya.userId())).thenReturn(true);
        changePassword(maya, PASSWORD, "N3w-password!").andExpect(status().isTooManyRequests());

        me(phone).andExpect(status().isOk());
        login(maya.email(), PASSWORD).andExpect(status().isOk());
        assertEquals(0, auditCount("user.password_changed"));
    }

    @Test
    void testChangePasswordRefusesAccountsWithoutOne() throws Exception {
        SignedIn maya = signUp("maya");
        UserEntity user = users.findById(maya.userId()).orElseThrow();
        user.setPasswordHash(null);
        users.save(user);

        changePassword(maya, PASSWORD, "N3w-password!").andExpect(status().isConflict());
    }

    @Test
    void testSecurityEventsShowOnlyTheCallersNewestFirst() throws Exception {
        SignedIn maya = signUp("maya");
        SignedIn other = signUp("other");
        updateName(other, "Someone else").andExpect(status().isOk());
        changePassword(maya, PASSWORD, "N3w-password!").andExpect(status().isNoContent());

        send(maya, get("/api/auth/security-events")).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].eventType").value("user.password_changed"))
                .andExpect(jsonPath("$[0].userAgent").value(nullValue()))
                .andExpect(jsonPath("$[1].eventType").value("session.started"))
                .andExpect(jsonPath("$[1].userAgent").value("Laptop"));
        mockMvc.perform(get("/api/auth/security-events")).andExpect(status().isUnauthorized());
    }

    private ResultActions changePassword(SignedIn caller, String current, String next) throws Exception {
        return send(caller, post("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("currentPassword", current).put("newPassword", next).toString()));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("email", email).put("password", password).toString()));
    }

    private ResultActions me(SignedIn caller) throws Exception {
        return send(caller, get("/api/me"));
    }

    private ResultActions updateName(SignedIn caller, String name) throws Exception {
        return send(caller, patch("/api/me/profile").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("displayName", name).toString()));
    }

    private ResultActions revoke(SignedIn caller, UUID sessionId) throws Exception {
        return send(caller, delete("/api/auth/sessions/{id}", sessionId));
    }

    private ResultActions refresh(SignedIn caller) throws Exception {
        return mockMvc.perform(post("/api/public/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.createObjectNode().put("refreshToken", caller.refreshToken()).toString()));
    }

    private ResultActions send(SignedIn caller, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + caller.accessToken()));
    }

    private long auditCount(String eventType) {
        return auditLogs.findAll().stream().filter(e -> e.getEventType().equals(eventType)).count();
    }

    private SignedIn signUp(String name) throws Exception {
        return authenticate("/api/public/auth/signup", name + "-" + UUID.randomUUID() + "@example.com", "Laptop");
    }

    private SignedIn signIn(String email, String userAgent) throws Exception {
        return authenticate("/api/public/auth/login", email, userAgent);
    }

    private SignedIn authenticate(String path, String email, String userAgent) throws Exception {
        String body = mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.USER_AGENT, userAgent)
                        .content(objectMapper.createObjectNode().put("email", email).put("password", PASSWORD).toString()))
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString();
        JsonNode json = objectMapper.readTree(body);
        return new SignedIn(UUID.fromString(json.get("userId").asText()), UUID.fromString(json.get("sessionId").asText()),
                email, json.get("accessToken").asText(), json.get("refreshToken").asText());
    }

    private record SignedIn(UUID userId, UUID sessionId, String email, String accessToken, String refreshToken) {}
}
