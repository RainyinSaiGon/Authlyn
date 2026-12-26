package com.authlyn.modules.admin.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.modules.identity.domain.PlatformRole;
import com.authlyn.modules.identity.domain.RecoveryCodeEntity;
import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.TotpFactorEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.IdentityJpaRepository;
import com.authlyn.modules.identity.repository.RecoveryCodeJpaRepository;
import com.authlyn.modules.identity.repository.RefreshTokenJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.TotpFactorJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.identity.service.PlatformRoleService;
import com.authlyn.modules.org.domain.OrgMemberEntity;
import com.authlyn.modules.org.domain.OrganizationEntity;
import com.authlyn.modules.org.repository.OrgMemberJpaRepository;
import com.authlyn.modules.org.repository.OrgMemberRoleJpaRepository;
import com.authlyn.modules.org.repository.OrganizationJpaRepository;
import com.authlyn.modules.org.repository.RoleJpaRepository;
import com.authlyn.modules.platform.domain.AuditLogEntity;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.state.RedisSessionStateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-admin-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class AdminConsoleControllerIntegrationTest {

    private static final String PASSWORD = "SecurePass1!";

    @Autowired private WebApplicationContext context;
    @Autowired private UserJpaRepository users;
    @Autowired private SessionJpaRepository sessions;
    @Autowired private RefreshTokenJpaRepository refreshTokens;
    @Autowired private TotpFactorJpaRepository totpFactors;
    @Autowired private RecoveryCodeJpaRepository recoveryCodes;
    @Autowired private IdentityJpaRepository identities;
    @Autowired private OrganizationJpaRepository organizations;
    @Autowired private OrgMemberJpaRepository members;
    @Autowired private OrgMemberRoleJpaRepository memberRoles;
    @Autowired private RoleJpaRepository roles;
    @Autowired private AuditLogJpaRepository auditLogs;
    @Autowired private PlatformRoleService platformRoleService;

    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter loginAttemptLimiter;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Set<UUID> revokedInRedis = ConcurrentHashMap.newKeySet();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(mock());
        auditLogs.deleteAll();
        memberRoles.deleteAll();
        roles.deleteAll();
        members.deleteAll();
        organizations.deleteAll();
        recoveryCodes.deleteAll();
        totpFactors.deleteAll();
        identities.deleteAll();
        refreshTokens.deleteAll();
        sessions.deleteAll();
        users.deleteAll();
        revokedInRedis.clear();
        doAnswer(call -> revokedInRedis.add(call.getArgument(0)))
                .when(redisSessionStateService).revokeSession(any(), any(), any());
        when(redisSessionStateService.isSessionRevoked(any()))
                .thenAnswer(call -> revokedInRedis.contains(call.<UUID>getArgument(0)));
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/admin/stats", "/api/admin/users", "/api/admin/sessions",
            "/api/admin/organizations", "/api/admin/roles", "/api/admin/audit-log",
            "/api/admin/users/6f0c1f0e-0000-4000-8000-000000000000", "/api/admin/not-built-yet"})
    void testAdminPathsRejectAnonymousAndOrdinaryUsers(String path) throws Exception {
        signUp("member@example.com");
        String memberToken = login("member@example.com").accessToken();

        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(as(memberToken, get(path))).andExpect(status().isForbidden());
    }

    @Test
    void testOrdinaryUserCannotRevokeASession() throws Exception {
        signUp("member@example.com");
        signUp("victim@example.com");
        Login victim = login("victim@example.com");

        mockMvc.perform(as(login("member@example.com").accessToken(), delete("/api/admin/sessions/" + victim.sessionId())))
                .andExpect(status().isForbidden());

        assertNull(sessions.findById(victim.sessionId()).orElseThrow().getRevokedAt());
    }

    @Test
    void testBootstrapPromotesOnlyVerifiedActiveUsers() throws Exception {
        signUp("verified@example.com");
        signUp("unverified@example.com");
        signUp("deleted@example.com");
        edit("verified@example.com", user -> user.setEmailVerified(true));
        edit("deleted@example.com", user -> {
            user.setEmailVerified(true);
            user.setDeletedAt(Instant.now());
        });

        platformRoleService.bootstrapAdmins(List.of(" Verified@Example.com ", "unverified@example.com",
                "deleted@example.com", "nobody@example.com"));

        assertEquals(PlatformRole.ADMIN, users.findByEmail("verified@example.com").orElseThrow().getPlatformRole());
        assertEquals(PlatformRole.USER, users.findByEmail("unverified@example.com").orElseThrow().getPlatformRole());
        assertEquals(PlatformRole.USER, users.findByEmail("deleted@example.com").orElseThrow().getPlatformRole());
        assertEquals(1, auditEvents("user.platform_admin_granted").size());
    }

    @Test
    void testRefreshPicksUpPromotionAndDemotion() throws Exception {
        signUp("admin@example.com");
        Login before = login("admin@example.com");
        mockMvc.perform(as(before.accessToken(), get("/api/admin/stats"))).andExpect(status().isForbidden());

        edit("admin@example.com", user -> user.setPlatformRole(PlatformRole.ADMIN));
        JsonNode promoted = refresh(before.refreshToken());
        mockMvc.perform(as(promoted.get("accessToken").asText(), get("/api/admin/stats"))).andExpect(status().isOk());

        edit("admin@example.com", user -> user.setPlatformRole(PlatformRole.USER));
        JsonNode demoted = refresh(promoted.get("refreshToken").asText());
        mockMvc.perform(as(demoted.get("accessToken").asText(), get("/api/admin/stats"))).andExpect(status().isForbidden());
    }

    @Test
    void testStatsCountsUsersSessionsAndSignInsPerUtcDay() throws Exception {
        String token = adminToken();
        signUp("old@example.com");
        UserEntity old = users.findByEmail("old@example.com").orElseThrow();
        // Three days ago, already expired: a past sign-in, but not an active session.
        Instant threeDaysAgo = Instant.now().minus(Duration.ofDays(3));
        saveSession(old.getId(), threeDaysAgo, threeDaysAgo.plusSeconds(60));
        organization("acme", old.getId(), "admin");

        // Sessions so far: admin sign-up + login, old sign-up, and the expired one.
        mockMvc.perform(as(token, get("/api/admin/stats").param("days", "7")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.users").value(2))
                .andExpect(jsonPath("$.newUsersLast7Days").value(2))
                .andExpect(jsonPath("$.organizations").value(1))
                .andExpect(jsonPath("$.activeSessions").value(3))
                .andExpect(jsonPath("$.signInsLast24Hours").value(3))
                .andExpect(jsonPath("$.signInsByDay", hasSize(7)))
                .andExpect(jsonPath("$.signInsByDay[*].count", contains(0, 0, 0, 1, 0, 0, 3)))
                .andExpect(jsonPath("$.signInsByDay[3].date").value(threeDaysAgo.toString().substring(0, 10)))
                .andExpect(jsonPath("$.recentSignIns", hasSize(4)))
                .andExpect(jsonPath("$.recentSignIns[0].email").value("old@example.com"));
    }

    @Test
    void testUsersCanBeSearchedFilteredAndPaged() throws Exception {
        String token = adminToken();
        signUp("maya_tran@example.com");
        signUp("mayaXtran@example.com");
        edit("maya_tran@example.com", user -> user.setDisplayName("Maya Tran"));
        UserEntity maya = users.findByEmail("maya_tran@example.com").orElseThrow();
        organization("acme", maya.getId(), "active");

        mockMvc.perform(as(token, get("/api/admin/users")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3));
        // "_" is matched literally, not as a wildcard.
        mockMvc.perform(as(token, get("/api/admin/users").param("q", "MAYA_t")))
                .andExpect(jsonPath("$.items[*].email", contains("maya_tran@example.com")))
                .andExpect(jsonPath("$.items[0].platformRole").value("user"))
                .andExpect(jsonPath("$.items[0].organizations[0].slug").value("acme"))
                .andExpect(jsonPath("$.items[0].organizations[0].membership").value("active"))
                .andExpect(jsonPath("$.items[0].lastActiveAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist());
        mockMvc.perform(as(token, get("/api/admin/users").param("q", "maya tr")))
                .andExpect(jsonPath("$.totalItems").value(1));
        mockMvc.perform(as(token, get("/api/admin/users").param("q", maya.getId().toString())))
                .andExpect(jsonPath("$.items[*].email", contains("maya_tran@example.com")));
        mockMvc.perform(as(token, get("/api/admin/users").param("role", "admin")))
                .andExpect(jsonPath("$.items[*].email", contains("admin@example.com")));
        mockMvc.perform(as(token, get("/api/admin/users").param("page", "1").param("size", "2")))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.totalPages").value(2));

        edit("maya_tran@example.com", user -> user.setDeletedAt(Instant.now()));
        mockMvc.perform(as(token, get("/api/admin/users").param("q", "maya_")))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void testInvalidParametersReturn400() throws Exception {
        String token = adminToken();
        for (String query : List.of("stats?days=0", "stats?days=91", "users?size=101", "users?page=-1",
                "users?role=owner", "sessions?size=0", "organizations?size=0", "roles?page=-1", "audit-log?size=101", "users/not-a-uuid")) {
            mockMvc.perform(as(token, get("/api/admin/" + query))).andExpect(status().isBadRequest());
        }
    }

    @Test
    void testUserDetailShowsSignInMethodsAndActiveSessions() throws Exception {
        String token = adminToken();
        signUp("maya@example.com");
        UserEntity maya = users.findByEmail("maya@example.com").orElseThrow();
        saveSession(maya.getId(), Instant.now().minusSeconds(120), Instant.now().minusSeconds(60));

        mockMvc.perform(as(token, get("/api/admin/users/" + maya.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("maya@example.com"))
                .andExpect(jsonPath("$.displayName", nullValue()))
                .andExpect(jsonPath("$.signInMethods", contains("password")))
                .andExpect(jsonPath("$.sessions", hasSize(1)))
                .andExpect(jsonPath("$.sessions[0].userAgent").value("Browser/1.0"));

        mockMvc.perform(as(token, get("/api/admin/users/" + UUID.randomUUID()))).andExpect(status().isNotFound());
        edit("maya@example.com", user -> user.setDeletedAt(Instant.now()));
        mockMvc.perform(as(token, get("/api/admin/users/" + maya.getId()))).andExpect(status().isNotFound());
    }

    @Test
    void testRevokingASessionSignsTheUserOutAndIsAuditedOnce() throws Exception {
        String token = adminToken();
        signUp("maya@example.com");
        Login maya = login("maya@example.com");

        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(as(token, delete("/api/admin/sessions/" + maya.sessionId())))
                    .andExpect(status().isNoContent());
        }

        mockMvc.perform(as(maya.accessToken(), get("/api/me"))).andExpect(status().isUnauthorized());
        mockMvc.perform(refreshRequest(maya.refreshToken())).andExpect(status().isUnauthorized());
        assertEquals("admin_revoked", sessions.findById(maya.sessionId()).orElseThrow().getRevokeReason());

        List<AuditLogEntity> audit = auditEvents("session.admin_revoked");
        assertEquals(1, audit.size());
        assertEquals(users.findByEmail("admin@example.com").orElseThrow().getId(), audit.get(0).getActorUserId());
        assertEquals(users.findByEmail("maya@example.com").orElseThrow().getId(), audit.get(0).getTargetUserId());
        assertEquals(Map.of("sessionId", maya.sessionId().toString()), audit.get(0).getDetails());

        mockMvc.perform(as(token, delete("/api/admin/sessions/" + UUID.randomUUID()))).andExpect(status().isNotFound());
    }

    @Test
    void testTurningOffTwoStepSignInLetsTheUserInAndIsAuditedOnce() throws Exception {
        String token = adminToken();
        UUID mayaId = userWithTwoStepSignIn("maya@example.com");
        String path = "/api/admin/users/" + mayaId;
        mockMvc.perform(credentials("/api/public/auth/login", "maya@example.com")).andExpect(status().isAccepted());
        mockMvc.perform(as(token, get(path))).andExpect(jsonPath("$.twoStepSignIn").value(true));

        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(as(token, delete(path + "/mfa"))).andExpect(status().isNoContent());
        }

        login("maya@example.com");
        mockMvc.perform(as(token, get(path))).andExpect(jsonPath("$.twoStepSignIn").value(false));
        assertEquals(0, recoveryCodes.count());
        List<AuditLogEntity> audit = auditEvents("mfa.admin_removed");
        assertEquals(1, audit.size());
        assertEquals(users.findByEmail("admin@example.com").orElseThrow().getId(), audit.get(0).getActorUserId());
        assertEquals(mayaId, audit.get(0).getTargetUserId());
        verify(mailService).send(argThat(mail -> mail.templateName().equals("mfa-removed-by-admin")
                && mail.to().equals("maya@example.com")));
    }

    @Test
    void testTurningOffTwoStepSignInIsRefusedForOthersThemselvesAndDeletedUsers() throws Exception {
        String token = adminToken();
        UUID adminId = users.findByEmail("admin@example.com").orElseThrow().getId();
        UUID mayaId = userWithTwoStepSignIn("maya@example.com");
        signUp("member@example.com");
        String member = login("member@example.com").accessToken();

        mockMvc.perform(as(member, delete("/api/admin/users/" + mayaId + "/mfa"))).andExpect(status().isForbidden());
        mockMvc.perform(as(token, delete("/api/admin/users/" + adminId + "/mfa"))).andExpect(status().isConflict());
        mockMvc.perform(as(token, delete("/api/admin/users/" + UUID.randomUUID() + "/mfa"))).andExpect(status().isNotFound());
        edit("maya@example.com", user -> user.setDeletedAt(Instant.now()));
        mockMvc.perform(as(token, delete("/api/admin/users/" + mayaId + "/mfa"))).andExpect(status().isNotFound());

        assertEquals(1, totpFactors.count());
        assertEquals(0, auditEvents("mfa.admin_removed").size());
    }

    private UUID userWithTwoStepSignIn(String email) throws Exception {
        signUp(email);
        UUID userId = users.findByEmail(email).orElseThrow().getId();
        TotpFactorEntity factor = new TotpFactorEntity(userId, "unreadable");
        factor.confirm(1);
        totpFactors.save(factor);
        recoveryCodes.save(new RecoveryCodeEntity(userId, "hash-" + userId));
        return userId;
    }

    @Test
    void testSessionRevokedByRefreshTokenReuseLeavesTheActiveList() throws Exception {
        String token = adminToken();
        signUp("maya@example.com");
        Login maya = login("maya@example.com");
        refresh(maya.refreshToken());

        // Replaying it twice is one incident, so one audit row.
        mockMvc.perform(refreshRequest(maya.refreshToken())).andExpect(status().isUnauthorized());
        mockMvc.perform(refreshRequest(maya.refreshToken())).andExpect(status().isUnauthorized());

        assertEquals(1, auditEvents("session.refresh_reuse_detected").size());
        assertNotNull(sessions.findById(maya.sessionId()).orElseThrow().getRevokedAt());
        mockMvc.perform(as(token, get("/api/admin/sessions")))
                .andExpect(jsonPath("$.items[?(@.id == '" + maya.sessionId() + "')]", hasSize(0)));
    }

    @Test
    void testOrganizationAndRoleChangesAppearInTheAdminListsAndTheAuditLog() throws Exception {
        String token = adminToken();
        signUp("owner@example.com");
        signUp("maya@example.com");
        String owner = login("owner@example.com").accessToken();
        UUID mayaId = users.findByEmail("maya@example.com").orElseThrow().getId();

        String org = created(owner, "/api/orgs", Map.of("name", "Acme", "slug", "acme"));
        String member = created(owner, "/api/orgs/" + org + "/members", Map.of("userId", mayaId));
        String role = created(owner, "/api/orgs/" + org + "/roles", Map.of("key", "billing", "name", "Billing"));
        String assignments = "/api/orgs/" + org + "/members/" + member + "/roles";
        mockMvc.perform(as(owner, jsonPost(assignments, Map.of("roleId", role)))).andExpect(status().isNoContent());

        mockMvc.perform(as(token, get("/api/admin/organizations")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("acme")))
                .andExpect(jsonPath("$.items[0].members").value(2))
                .andExpect(jsonPath("$.items[0].roles").value(1));
        mockMvc.perform(as(token, get("/api/admin/roles")))
                .andExpect(jsonPath("$.items[*].key", contains("billing")))
                .andExpect(jsonPath("$.items[0].organization.name").value("Acme"))
                .andExpect(jsonPath("$.items[0].assignments").value(1));

        // Repeating a revoke changes nothing, so only the first one is recorded.
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(as(owner, delete(assignments + "/" + role))).andExpect(status().isNoContent());
        }

        mockMvc.perform(as(token, get("/api/admin/audit-log")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].eventType", contains("role.revoked", "role.assigned", "role.created",
                        "organization.member_added", "organization.created",
                        "user.created", "user.created", "user.created")))
                .andExpect(jsonPath("$.items[1].actor.email").value("owner@example.com"))
                .andExpect(jsonPath("$.items[1].target.email").value("maya@example.com"))
                .andExpect(jsonPath("$.items[1].organization.name").value("Acme"))
                .andExpect(jsonPath("$.items[1].details.role").value("billing"))
                .andExpect(jsonPath("$.items[4].target", nullValue()));
        mockMvc.perform(as(token, get("/api/admin/audit-log").param("event", "role.created")))
                .andExpect(jsonPath("$.totalItems").value(1));
        mockMvc.perform(as(token, get("/api/admin/audit-log").param("q", "MAYA@")))
                .andExpect(jsonPath("$.totalItems").value(4));
        mockMvc.perform(as(token, get("/api/admin/audit-log").param("q", "maya_")))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    private String created(String token, String path, Map<String, ?> body) throws Exception {
        return objectMapper.readTree(mockMvc.perform(as(token, jsonPost(path, body))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    private MockHttpServletRequestBuilder jsonPost(String path, Map<String, ?> body) throws Exception {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    private List<AuditLogEntity> auditEvents(String eventType) {
        return auditLogs.findAll().stream().filter(event -> event.getEventType().equals(eventType)).toList();
    }

    private record Login(UUID sessionId, String accessToken, String refreshToken) {}

    private String adminToken() throws Exception {
        signUp("admin@example.com");
        edit("admin@example.com", user -> user.setPlatformRole(PlatformRole.ADMIN));
        return login("admin@example.com").accessToken();
    }

    private void signUp(String email) throws Exception {
        mockMvc.perform(credentials("/api/public/auth/signup", email)).andExpect(status().isCreated());
    }

    private Login login(String email) throws Exception {
        JsonNode body = json(credentials("/api/public/auth/login", email));
        return new Login(UUID.fromString(body.get("sessionId").asText()),
                body.get("accessToken").asText(), body.get("refreshToken").asText());
    }

    private MockHttpServletRequestBuilder credentials(String path, String email) throws Exception {
        return post(path).contentType(MediaType.APPLICATION_JSON).header(HttpHeaders.USER_AGENT, "Browser/1.0")
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD)));
    }

    private JsonNode refresh(String refreshToken) throws Exception {
        return json(refreshRequest(refreshToken));
    }

    private MockHttpServletRequestBuilder refreshRequest(String refreshToken) throws Exception {
        return post("/api/public/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("refreshToken", refreshToken)));
    }

    private JsonNode json(MockHttpServletRequestBuilder request) throws Exception {
        return objectMapper.readTree(mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void edit(String email, java.util.function.Consumer<UserEntity> change) {
        UserEntity user = users.findByEmail(email).orElseThrow();
        change.accept(user);
        users.save(user);
    }

    private void saveSession(UUID userId, Instant createdAt, Instant expiresAt) {
        SessionEntity session = new SessionEntity();
        session.setId(UUID.randomUUID());
        session.setUserId(userId);
        session.setCreatedAt(createdAt);
        session.setLastSeenAt(createdAt);
        session.setExpiresAt(expiresAt);
        sessions.save(session);
    }

    private void organization(String slug, UUID memberId, String membership) {
        OrganizationEntity organization = new OrganizationEntity();
        organization.setId(UUID.randomUUID());
        organization.setSlug(slug);
        organization.setName(slug);
        organization.setCreatedAt(Instant.now());
        organization.setUpdatedAt(Instant.now());
        organizations.save(organization);
        OrgMemberEntity member = new OrgMemberEntity();
        member.setId(UUID.randomUUID());
        member.setOrgId(organization.getId());
        member.setUserId(memberId);
        member.setStatus(membership);
        member.setCreatedAt(Instant.now());
        members.save(member);
    }
}
