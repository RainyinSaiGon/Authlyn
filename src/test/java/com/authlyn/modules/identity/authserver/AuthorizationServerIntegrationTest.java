package com.authlyn.modules.identity.authserver;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import com.authlyn.modules.identity.domain.PlatformRole;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.dto.RegisterOAuthClientRequest;
import com.authlyn.modules.identity.dto.UpdateOAuthClientRequest;
import com.authlyn.modules.identity.domain.OAuthClientType;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.identity.service.LogoutService;
import com.authlyn.modules.identity.service.OAuthClientService;
import com.authlyn.modules.platform.repository.AuditLogJpaRepository;
import com.authlyn.shared.security.jwt.RsaKeyService;
import com.authlyn.shared.security.state.RedisSessionStateService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Signs users in to applications over HTTP, on H2 with the real migrations of the tables that have no entities. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-authserver-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.defer-datasource-initialization=true",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/migration/V8__oauth_clients.sql,"
                + "classpath:db/migration/V9__oauth_authorizations.sql"
})
class AuthorizationServerIntegrationTest {

    private static final String EMAIL = "ada@example.com";
    private static final String PASSWORD = "Str0ng!Passw0rd";
    private static final String CALLBACK = "https://acme.example/callback";
    private static final String VERIFIER = "a-code-verifier-that-is-long-enough-for-pkce-0123456789";
    private static final String FRONTEND = "http://localhost:5173";

    @Autowired private WebApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserJpaRepository users;
    @Autowired private SessionJpaRepository sessions;
    @Autowired private AuditLogJpaRepository auditLogs;
    @Autowired private OAuthClientService clientService;
    @Autowired private LogoutService logoutService;
    @Autowired private RsaKeyService rsaKeyService;
    @MockitoBean private RedisSessionStateService redisSessionStateService;

    private final ObjectMapper json = new ObjectMapper();
    private final UUID userId = UUID.randomUUID();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM oauth2_registered_client");
        auditLogs.deleteAll();
        sessions.deleteAll();
        users.deleteAll();
        UserEntity user = new UserEntity();
        user.setId(userId);
        user.setEmail(EMAIL);
        user.setEmailVerified(true);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setDisplayName("Ada");
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        users.save(user);
        register("acme", OAuthClientType.PUBLIC, false,
                List.of("openid", "profile", "email", "offline_access", "orgs:read"));
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity())
                .build();
    }

    // ----- Signing in -----

    @Test
    void testSignsAUserInToAnApplicationFromStartToFinish() throws Exception {
        URI request = authorizeUri(Map.of("scope", "openid profile email offline_access orgs:read", "nonce", "n-1"));

        // Not signed in: to the sign-in page, which gets the request to come back to.
        String signInPage = redirectOf(mockMvc.perform(get(request)));
        assertTrue(signInPage.startsWith(FRONTEND + "/auth/sign-in?flow=oauth&request="), signInPage);
        assertEquals(request.getRawQuery(), parameter(signInPage, "request"));

        // Signed in: to the permission page.
        Cookie cookie = signIn();
        String consentPage = redirectOf(mockMvc.perform(get(request).cookie(cookie)));
        assertTrue(consentPage.startsWith(FRONTEND + "/oauth/consent?"), consentPage);
        assertEquals(Set.of("openid", "profile", "email", "offline_access", "orgs:read"),
                Set.of(parameter(consentPage, "scope").split(" ")));

        // Allowed: back to the application, with a code it exchanges for tokens.
        String callback = redirectOf(consent(cookie, consentPage, "openid", "profile", "email", "offline_access", "orgs:read"));
        assertTrue(callback.startsWith(CALLBACK + "?code="), callback);
        assertEquals("app-state", parameter(callback, "state"));
        JsonNode tokens = exchange(parameter(callback, "code"));

        String sessionId = sessions.findAll().getFirst().getId().toString();
        Jwt access = decode(tokens, "access_token");
        assertEquals(userId.toString(), access.getSubject());
        assertEquals(List.of("authlyn-api"), access.getAudience());
        assertEquals("email offline_access openid orgs:read profile", access.getClaimAsString("scope"));
        assertEquals("acme", access.getClaimAsString("client_id"));
        assertEquals(sessionId, access.getClaimAsString("sid"));
        assertEquals(List.of("pwd"), access.getClaimAsStringList("amr"));
        assertNull(access.getClaim("email"));

        Jwt id = decode(tokens, "id_token");
        assertEquals(List.of("acme"), id.getAudience());
        assertEquals("n-1", id.getClaimAsString("nonce"));
        assertEquals(EMAIL, id.getClaimAsString("email"));
        assertEquals(true, id.getClaim("email_verified"));
        assertEquals("Ada", id.getClaimAsString("name"));
        assertEquals(sessionId, id.getClaimAsString("sid"));
        assertEquals(List.of("pwd"), id.getClaimAsStringList("amr"));
        assertNotNull(id.getClaim("auth_time"));

        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sub").value(userId.toString()))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.name").value("Ada"));

        // The user has decided, so the next sign-in goes straight through.
        assertTrue(redirectOf(mockMvc.perform(get(request).cookie(cookie))).startsWith(CALLBACK + "?code="));
    }

    @Test
    void testAnApplicationsTokenReachesOnlyWhatItsScopesAllow() throws Exception {
        JsonNode tokens = tokensFor("openid orgs:read");

        mockMvc.perform(get("/api/orgs").header(HttpHeaders.AUTHORIZATION, bearer(tokens))).andExpect(status().isOk());
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, bearer(tokens))).andExpect(status().isForbidden());
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$.name").doesNotExist());
        // An ID token is for the application, not for calling anything.
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.get("id_token").asString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testUserInfoNeedsTheOpenidScope() throws Exception {
        JsonNode tokens = tokensFor("orgs:read");

        assertNull(tokens.get("id_token"));
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/userinfo")).andExpect(status().isUnauthorized());
    }

    @Test
    void testAConfidentialApplicationNeedsItsSecret() throws Exception {
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        Cookie cookie = signIn();
        String code = codeFrom(cookie, Map.of("client_id", "server", "scope", "openid"));

        Map<String, String> form = codeForm(code);
        form.put("client_id", "server");
        token(form).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("invalid_client"));
        form.remove("client_id");
        mockMvc.perform(form(form).with(basic("server", "wrong"))).andExpect(status().isUnauthorized());
        mockMvc.perform(form(form).with(basic("server", secret))).andExpect(status().isOk())
                .andExpect(jsonPath("$.id_token").exists())
                .andExpect(jsonPath("$.refresh_token").doesNotExist());
    }

    @Test
    void testRejectsAWrongPasswordWithoutACookie() throws Exception {
        mockMvc.perform(post("/api/public/auth/browser-session").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", EMAIL, "password", "wrong"))))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void testKeepsTheCookieAwayFromScriptsAndOtherSites() throws Exception {
        String cookie = signInResponse().getHeader(HttpHeaders.SET_COOKIE);

        for (String attribute : List.of("HttpOnly", "Secure", "SameSite=Lax", "Path=/")) {
            assertTrue(cookie.contains(attribute), cookie);
        }
        // Applications know the session id from their tokens, so it must not work as the cookie.
        Cookie sessionId = new Cookie("AUTHLYN_AS", sessions.findAll().getFirst().getId().toString());
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of())).cookie(sessionId))).contains("/auth/sign-in"));
    }

    // ----- The authorization request -----

    @Test
    void testNeverRedirectsToAnApplicationThatIsNotRegisteredOrDisabled() throws Exception {
        for (Map<String, String> bad : List.of(
                Map.of("client_id", "nobody"),
                Map.of("redirect_uri", "https://evil.example/callback"),
                Map.of("redirect_uri", CALLBACK + "/more"),
                Map.of("redirect_uri", ""))) {
            for (Cookie cookie : new Cookie[] {null, signIn()}) {
                MockHttpServletRequestBuilder request = get(authorizeUri(bad));
                String location = redirectOf(mockMvc.perform(cookie == null ? request : request.cookie(cookie)));
                assertTrue(location.startsWith(FRONTEND + "/oauth/error?error=invalid_request"), location);
            }
        }
        disable("acme");
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of()))))
                .startsWith(FRONTEND + "/oauth/error?error=invalid_request"));
    }

    @Test
    void testTellsTheApplicationAboutItsOtherMistakes() throws Exception {
        Map<Map<String, String>, String> mistakes = new LinkedHashMap<>();
        mistakes.put(Map.of("code_challenge", ""), "invalid_request");
        mistakes.put(Map.of("code_challenge_method", "plain"), "invalid_request");
        mistakes.put(Map.of("scope", "openid orgs:write"), "invalid_scope");
        mistakes.put(Map.of("scope", ""), "invalid_scope");
        mistakes.put(Map.of("prompt", "none"), "login_required");
        for (Map.Entry<Map<String, String>, String> mistake : mistakes.entrySet()) {
            String location = redirectOf(mockMvc.perform(get(authorizeUri(mistake.getKey()))));
            assertTrue(location.startsWith(CALLBACK + "?error=" + mistake.getValue()), mistake + " gave " + location);
            assertEquals("app-state", parameter(location, "state"));
        }
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of("prompt", "none"))).cookie(signIn())))
                .startsWith(CALLBACK + "?error=consent_required"));
    }

    @Test
    void testAsksForANewSignInOnceWhenTheApplicationWantsOne() throws Exception {
        Cookie cookie = signIn();
        for (Map<String, String> again : List.of(Map.of("prompt", "login"), Map.of("max_age", "0"),
                Map.of("prompt", "login consent"))) {
            if (again.containsKey("max_age")) {
                Thread.sleep(5);
            }
            String location = redirectOf(mockMvc.perform(get(authorizeUri(again)).cookie(cookie)));
            assertTrue(location.contains("/auth/sign-in"), again + " gave " + location);
            String next = parameter(location, "request");
            assertFalse(next.contains("login") || next.contains("max_age"), next);
            assertEquals(again.toString().contains("consent"), next.contains("prompt=consent"));
        }
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of("max_age", "3600"))).cookie(cookie)))
                .contains("/oauth/consent"));
    }

    @Test
    void testGivesTheAdminScopeOnlyToPlatformAdmins() throws Exception {
        register("console", OAuthClientType.PUBLIC, true, List.of("openid", "admin", "offline_access"));
        Cookie cookie = signIn();
        Map<String, String> asAdmin = Map.of("client_id", "console", "scope", "openid admin offline_access");

        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(asAdmin)).cookie(cookie)))
                .startsWith(CALLBACK + "?error=invalid_scope"));

        setRole(PlatformRole.ADMIN);
        Map<String, String> form = codeForm(codeFrom(cookie, asAdmin));
        form.put("client_id", "console");
        JsonNode tokens = body(token(form).andExpect(status().isOk()));
        mockMvc.perform(get("/api/admin/stats").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isOk());

        // No longer an admin: the next refresh is refused.
        setRole(PlatformRole.USER);
        refresh(tokens, "console").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_scope"));
    }

    // ----- Consent -----

    @Test
    void testDecliningGoesBackToTheApplicationAndKeepsWhatWasAllowedBefore() throws Exception {
        Cookie cookie = signIn();
        codeFrom(cookie, Map.of("scope", "openid profile"));
        String consentPage = redirectOf(mockMvc.perform(get(authorizeUri(Map.of("scope", "openid profile email"))).cookie(cookie)));

        String location = redirectOf(consent(cookie, consentPage));

        assertTrue(location.startsWith(CALLBACK + "?error=access_denied"), location);
        assertEquals("app-state", parameter(location, "state"));
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of("scope", "openid profile"))).cookie(cookie)))
                .startsWith(CALLBACK + "?code="));
        // The question was answered, so it can't be answered again.
        assertTrue(redirectOf(consent(cookie, consentPage, "openid", "profile", "email"))
                .startsWith(FRONTEND + "/oauth/error"));
    }

    @Test
    void testAsksEvenWhenTheApplicationOnlyWantsToKnowWhoTheUserIs() throws Exception {
        Cookie cookie = signIn();
        URI request = authorizeUri(Map.of("scope", "openid"));

        String consentPage = redirectOf(mockMvc.perform(get(request).cookie(cookie)));

        assertTrue(consentPage.startsWith(FRONTEND + "/oauth/consent"), consentPage);
        assertTrue(redirectOf(consent(cookie, consentPage, "openid")).startsWith(CALLBACK + "?code="));
        assertTrue(redirectOf(mockMvc.perform(get(request).cookie(cookie))).startsWith(CALLBACK + "?code="));
    }

    @Test
    void testOnlyTheUserWhoWasAskedCanAnswer() throws Exception {
        String consentPage = redirectOf(mockMvc.perform(get(authorizeUri(Map.of())).cookie(signIn())));
        addUser("eve@example.com");

        Cookie eve = signIn("eve@example.com");
        assertTrue(redirectOf(consent(eve, consentPage, "openid", "profile")).startsWith(FRONTEND + "/oauth/error"));
        assertTrue(redirectOf(consent(null, consentPage, "openid", "profile")).startsWith(FRONTEND + "/oauth/error"));
    }

    @Test
    void testDescribesTheRequestForThePermissionPage() throws Exception {
        Cookie cookie = signIn();
        codeFrom(cookie, Map.of("scope", "openid profile"));

        String details = "/api/public/oauth/consent-details?client_id={id}&scope={scope}";
        mockMvc.perform(get(details, "acme", "email openid").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.client.name").value("App acme"))
                .andExpect(jsonPath("$.signedInAs").value(EMAIL))
                .andExpect(jsonPath("$.requestedScopes[*].scope", contains("openid", "email")))
                .andExpect(jsonPath("$.previouslyGrantedScopes", contains("openid", "profile")));
        mockMvc.perform(get(details, "acme", "openid")).andExpect(status().isOk())
                .andExpect(jsonPath("$.signedInAs").isEmpty())
                .andExpect(jsonPath("$.previouslyGrantedScopes").isEmpty());
        disable("acme");
        mockMvc.perform(get(details, "acme", "openid")).andExpect(status().isNotFound());
    }

    // ----- Codes and refresh tokens -----

    @Test
    void testRejectsAWrongVerifierOrRedirectUriOrGrantType() throws Exception {
        String code = codeFrom(signIn(), Map.of());
        Map<String, String> form = codeForm(code);
        form.put("code_verifier", VERIFIER.replace('a', 'b'));
        token(form).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));
        form.put("code_verifier", VERIFIER);
        form.put("redirect_uri", CALLBACK + "/other");
        token(form).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));

        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        mockMvc.perform(form(Map.of("grant_type", "password")).with(basic("server", secret)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("unsupported_grant_type"));
    }

    @Test
    void testUsingACodeTwiceEndsWhatItGave() throws Exception {
        String code = codeFrom(signIn(), Map.of("scope", "openid offline_access"));
        JsonNode tokens = exchange(code);

        token(codeForm(code)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));

        refresh(tokens, "acme").andExpect(status().isBadRequest());
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
        verify(redisSessionStateService).denyToken(eq(decode(tokens, "access_token").getId()), any());
    }

    @Test
    void testRefreshesOnceWithEachTokenAndEndsEverythingOnReuse() throws Exception {
        JsonNode first = tokensFor("openid email offline_access");
        JsonNode second = body(refresh(first, "acme").andExpect(status().isOk()));
        assertNotEquals(first.get("refresh_token"), second.get("refresh_token"));
        assertEquals(decode(first, "id_token").getClaimAsString("sid"), decode(second, "id_token").getClaimAsString("sid"));
        // Fewer scopes for one access token don't cost the application its refresh token.
        Map<String, String> narrow = refreshForm(second, "acme");
        narrow.put("scope", "openid");
        JsonNode third = body(token(narrow).andExpect(status().isOk()));
        assertEquals("openid", decode(third, "access_token").getClaimAsString("scope"));
        JsonNode fourth = body(refresh(third, "acme").andExpect(status().isOk()));
        assertEquals("email offline_access openid", decode(fourth, "access_token").getClaimAsString("scope"));

        refresh(first, "acme").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));

        refresh(fourth, "acme").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));
        assertEquals(1, auditLogs.findAll().stream()
                .filter(event -> "oauth.refresh_reuse_detected".equals(event.getEventType())).count());
        verify(redisSessionStateService).denyToken(eq(decode(fourth, "access_token").getId()), any());
    }

    @Test
    void testGivesNoRefreshTokenWithoutOfflineAccess() throws Exception {
        assertNull(tokensFor("openid").get("refresh_token"));
    }

    @Test
    void testARefreshTokenWorksOnlyForItsOwnApplicationWhileEnabled() throws Exception {
        register("other", OAuthClientType.PUBLIC, false, List.of("openid", "offline_access"));
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid", "offline_access"));
        JsonNode tokens = tokensFor("openid offline_access");

        refresh(tokens, "other").andExpect(status().isBadRequest());
        refresh(tokens, "server").andExpect(status().isUnauthorized());
        mockMvc.perform(form(Map.of("grant_type", "refresh_token", "refresh_token",
                tokens.get("refresh_token").asString())).with(basic("server", secret))).andExpect(status().isBadRequest());
        disable("acme");
        refresh(tokens, "acme").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("invalid_client"));
    }

    @Test
    void testEndingTheSessionEndsWhatCameFromIt() throws Exception {
        Cookie cookie = signIn();
        JsonNode tokens = exchange(codeFrom(cookie, Map.of("scope", "openid offline_access")));
        String unusedCode = codeFrom(cookie, Map.of("scope", "openid offline_access"));

        logoutService.logoutAll(userId);

        refresh(tokens, "acme").andExpect(status().isBadRequest());
        token(codeForm(unusedCode)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of())).cookie(cookie))).contains("/auth/sign-in"));
    }

    @Test
    void testSigningOutOfTheBrowserSessionEndsIt() throws Exception {
        Cookie cookie = signIn();

        MockHttpServletResponse response = mockMvc.perform(delete("/api/public/auth/browser-session").cookie(cookie))
                .andExpect(status().isNoContent()).andReturn().getResponse();

        assertTrue(response.getHeader(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        assertNotNull(sessions.findAll().getFirst().getRevokedAt());
    }

    @Test
    void testStoresNoTokenInTheClear() throws Exception {
        String code = codeFrom(signIn(), Map.of("scope", "openid offline_access"));
        JsonNode tokens = exchange(code);

        String stored = jdbc.queryForList("SELECT * FROM oauth2_authorization").toString();
        for (String secret : List.of(code, tokens.get("access_token").asString(), tokens.get("id_token").asString(),
                tokens.get("refresh_token").asString())) {
            assertFalse(stored.contains(secret));
        }
        // Nor does a stored hash work as a token.
        String hash = jdbc.queryForObject("SELECT refresh_token_value FROM oauth2_authorization", String.class);
        token(new LinkedHashMap<>(Map.of("grant_type", "refresh_token", "refresh_token", hash, "client_id", "acme")))
                .andExpect(status().isBadRequest());
    }

    // ----- Applications a user allowed -----

    @Test
    void testListsWhatTheUserAllowedAndTakesItBack() throws Exception {
        register("console", OAuthClientType.PUBLIC, true, List.of("openid"));
        Cookie cookie = signIn();
        JsonNode tokens = exchange(codeFrom(cookie, Map.of("scope", "openid offline_access")));
        String unusedCode = codeFrom(cookie, Map.of("scope", "openid offline_access"));
        // A trusted application never asked, so there is nothing to list.
        codeFrom(cookie, Map.of("client_id", "console", "scope", "openid"));
        String own = ownToken(EMAIL);
        String path = "/api/me/oauth/authorizations";

        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, own))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].clientId", contains("acme")))
                .andExpect(jsonPath("$[0].name").value("App acme"))
                .andExpect(jsonPath("$[0].scopes[*].scope", contains("openid", "offline_access")))
                .andExpect(jsonPath("$[0].grantedAt").exists());
        // An application can't see or change this, not even its own entry.
        mockMvc.perform(delete(path + "/acme").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete(path + "/acme").header(HttpHeaders.AUTHORIZATION, own)).andExpect(status().isNoContent());

        refresh(tokens, "acme").andExpect(status().isBadRequest());
        token(codeForm(unusedCode)).andExpect(status().isBadRequest());
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
        verify(redisSessionStateService).endApplicationAccess(eq(userId.toString()), eq("acme"), any(), any());
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of("scope", "openid"))).cookie(cookie)))
                .contains("/oauth/consent"));
        assertEquals(1, auditLogs.findAll().stream()
                .filter(event -> "oauth.grant_revoked".equals(event.getEventType())).count());
        mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, own)).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(delete(path + "/acme").header(HttpHeaders.AUTHORIZATION, own)).andExpect(status().isNotFound());
    }

    @Test
    void testTakingAccessBackLeavesOtherUsersAlone() throws Exception {
        addUser("eve@example.com");
        JsonNode tokens = tokensFor("openid offline_access");

        mockMvc.perform(delete("/api/me/oauth/authorizations/acme")
                .header(HttpHeaders.AUTHORIZATION, ownToken("eve@example.com"))).andExpect(status().isNotFound());

        refresh(tokens, "acme").andExpect(status().isOk());
    }

    @Test
    void testRefusesAnApplicationsTokenOnceItsAccessEnded() throws Exception {
        JsonNode tokens = tokensFor("openid orgs:read");
        mockMvc.perform(get("/api/orgs").header(HttpHeaders.AUTHORIZATION, bearer(tokens))).andExpect(status().isOk());

        when(redisSessionStateService.isApplicationAccessEnded(eq(userId.toString()), eq("acme"), any())).thenReturn(true);

        mockMvc.perform(get("/api/orgs").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, ownToken(EMAIL))).andExpect(status().isOk());
    }

    @Test
    void testTellsApplicationsThatTheUserPassedTheSecondStep() throws Exception {
        Cookie cookie = signIn();
        jdbc.update("UPDATE sessions SET multi_factor = TRUE");

        JsonNode tokens = exchange(codeFrom(cookie, Map.of("scope", "openid")));

        assertEquals(List.of("pwd", "mfa"), decode(tokens, "id_token").getClaimAsStringList("amr"));
        assertEquals(List.of("pwd", "mfa"), decode(tokens, "access_token").getClaimAsStringList("amr"));
    }

    // ----- Signing out -----

    @Test
    void testAnApplicationSignsItsUserOutWithAnyOfItsIdTokens() throws Exception {
        allowSignOutTo("https://acme.example/bye");
        Cookie cookie = signIn();
        JsonNode first = exchange(codeFrom(cookie, Map.of("scope", "openid offline_access")));
        JsonNode second = body(refresh(first, "acme").andExpect(status().isOk()));

        MockHttpServletResponse response = signOut(cookie, Map.of("id_token_hint", first.get("id_token").asString(),
                "post_logout_redirect_uri", "https://acme.example/bye", "state", "a b"));

        assertEquals("https://acme.example/bye?state=a%20b", response.getRedirectedUrl());
        assertTrue(response.getHeader(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        assertNotNull(sessions.findAll().getFirst().getRevokedAt());
        refresh(second, "acme").andExpect(status().isBadRequest());
        // Asking again changes nothing, and says nothing about the session.
        assertEquals(FRONTEND + "/oauth/signed-out",
                signOut(null, Map.of("id_token_hint", second.get("id_token").asString())).getRedirectedUrl());
    }

    @Test
    void testSigningOutLeavesAnotherUsersSignInAlone() throws Exception {
        addUser("eve@example.com");
        JsonNode tokens = tokensFor("openid");
        Cookie eve = signIn("eve@example.com");

        MockHttpServletResponse response = signOut(eve, Map.of("id_token_hint", tokens.get("id_token").asString()));

        assertNull(response.getHeader(HttpHeaders.SET_COOKIE));
        assertTrue(redirectOf(mockMvc.perform(get(authorizeUri(Map.of())).cookie(eve))).contains("/oauth/consent"));
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void testRefusesToSignOutOnAnythingButItsOwnIdToken() throws Exception {
        JsonNode tokens = tokensFor("openid");
        String idToken = tokens.get("id_token").asString();
        String error = FRONTEND + "/oauth/error?error=invalid_logout_request";

        for (Map<String, String> bad : List.of(
                Map.of("state", "s"),
                Map.of("id_token_hint", "nonsense"),
                Map.of("id_token_hint", idToken.substring(0, idToken.length() - 8) + "AAAAAAAA"),
                Map.of("id_token_hint", tokens.get("access_token").asString()),
                Map.of("id_token_hint", ownToken(EMAIL).substring("Bearer ".length())),
                Map.of("id_token_hint", idToken, "client_id", "other"),
                Map.of("id_token_hint", idToken, "post_logout_redirect_uri", "https://evil.example/"))) {
            assertEquals(error, signOut(null, bad).getRedirectedUrl(), bad.toString());
        }
        assertTrue(sessions.findAll().stream().allMatch(session -> session.getRevokedAt() == null));
    }

    // ----- Ending and checking one token -----

    @Test
    void testRevokingARefreshTokenEndsTheApplicationsAccess() throws Exception {
        JsonNode tokens = tokensFor("openid offline_access");

        revoke(tokens.get("refresh_token").asString(), "acme").andExpect(status().isOk());

        refresh(tokens, "acme").andExpect(status().isBadRequest());
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
        verify(redisSessionStateService).denyToken(eq(decode(tokens, "access_token").getId()), any());
        revoke("unknown", "acme").andExpect(status().isOk());
    }

    @Test
    void testRevokingAnAccessTokenKeepsTheRefreshToken() throws Exception {
        JsonNode tokens = tokensFor("openid offline_access");

        revoke(tokens.get("access_token").asString(), "acme").andExpect(status().isOk());

        verify(redisSessionStateService).denyToken(eq(decode(tokens, "access_token").getId()), any());
        refresh(tokens, "acme").andExpect(status().isOk());
    }

    @Test
    void testOnlyTheApplicationItselfCanRevokeItsTokens() throws Exception {
        register("other", OAuthClientType.PUBLIC, false, List.of("openid"));
        register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        JsonNode tokens = tokensFor("openid offline_access");
        String token = tokens.get("refresh_token").asString();

        revoke(token, "other").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_client"));
        // An application with a secret has to use it.
        revoke(token, "server").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("invalid_client"));
        mockMvc.perform(post("/oauth2/revoke").param("token", token)).andExpect(status().isUnauthorized());

        refresh(tokens, "acme").andExpect(status().isOk());
    }

    @Test
    void testTellsAServerWhatATokenIsWorth() throws Exception {
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        JsonNode tokens = tokensFor("openid orgs:read");
        String token = tokens.get("access_token").asString();

        introspect(token, secret).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.sub").value(userId.toString()))
                .andExpect(jsonPath("$.client_id").value("acme"))
                .andExpect(jsonPath("$.scope").value("openid orgs:read"))
                .andExpect(jsonPath("$.aud").value("authlyn-api"))
                .andExpect(jsonPath("$.sid").exists())
                .andExpect(jsonPath("$.exp").isNumber());
        introspect("unknown", secret).andExpect(content().json("{\"active\":false}"));
        // Without a secret, nobody gets an answer.
        mockMvc.perform(post("/oauth2/introspect").param("token", token).param("client_id", "acme"))
                .andExpect(status().isUnauthorized());

        logoutService.logoutAll(userId);
        introspect(token, secret).andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.sub").doesNotExist());
    }

    @Test
    void testADisabledApplicationsTokensAreWorthNothing() throws Exception {
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        JsonNode tokens = tokensFor("openid");
        disable("acme");

        introspect(tokens.get("access_token").asString(), secret).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/userinfo").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
    }

    // ----- Services -----

    @Test
    void testAServiceGetsATokenOfItsOwnThatReachesNoUsersData() throws Exception {
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid"));
        Map<String, String> asService = Map.of("grant_type", "client_credentials");

        JsonNode tokens = body(mockMvc.perform(form(asService).with(basic("server", secret))).andExpect(status().isOk()));

        assertNull(tokens.get("refresh_token"));
        assertNull(tokens.get("id_token"));
        Jwt access = decode(tokens, "access_token");
        assertEquals("server", access.getSubject());
        assertEquals("server", access.getClaimAsString("client_id"));
        assertEquals(List.of("authlyn-api"), access.getAudience());
        assertNull(access.getClaim("sid"));
        assertNull(access.getClaim("scope"));
        for (String path : List.of("/api/me", "/api/orgs", "/api/admin/stats", "/api/auth/sessions")) {
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, bearer(tokens))).andExpect(status().isForbidden());
        }
        introspect(tokens.get("access_token").asString(), secret).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.sub").value("server"));

        mockMvc.perform(post("/oauth2/revoke").param("token", tokens.get("access_token").asString())
                .with(basic("server", secret))).andExpect(status().isOk());
        introspect(tokens.get("access_token").asString(), secret).andExpect(jsonPath("$.active").value(false));
        verify(redisSessionStateService).denyToken(eq(access.getId()), any());
    }

    @Test
    void testRefusesServiceTokensForScopesOrApplicationsThatNeedAUser() throws Exception {
        String secret = register("server", OAuthClientType.CONFIDENTIAL, true, List.of("openid", "orgs:read"));
        String website = register("website", OAuthClientType.CONFIDENTIAL, false, List.of("openid", "offline_access"));

        for (String scope : List.of("openid", "orgs:read")) {
            mockMvc.perform(form(Map.of("grant_type", "client_credentials", "scope", scope)).with(basic("server", secret)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_scope"));
        }
        mockMvc.perform(form(Map.of("grant_type", "client_credentials")).with(basic("website", website)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("unauthorized_client"));
        token(Map.of("grant_type", "client_credentials", "client_id", "acme")).andExpect(status().isUnauthorized());
    }

    @Test
    void testRefusesARevokedTokenAtTheApi() throws Exception {
        JsonNode tokens = tokensFor("openid orgs:read");
        when(redisSessionStateService.isTokenDenied(decode(tokens, "access_token").getId())).thenReturn(true);

        mockMvc.perform(get("/api/orgs").header(HttpHeaders.AUTHORIZATION, bearer(tokens)))
                .andExpect(status().isUnauthorized());
    }

    // ----- Discovery -----

    @Test
    void testDescribesOnlyWhatWorks() throws Exception {
        for (String path : List.of("/.well-known/openid-configuration", "/.well-known/oauth-authorization-server")) {
            mockMvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.issuer").value("http://localhost:8080"))
                    .andExpect(jsonPath("$.authorization_endpoint").value("http://localhost:8080/oauth2/authorize"))
                    .andExpect(jsonPath("$.jwks_uri").value("http://localhost:8080/.well-known/jwks.json"))
                    .andExpect(jsonPath("$.grant_types_supported", contains("authorization_code", "refresh_token", "client_credentials")))
                    .andExpect(jsonPath("$.revocation_endpoint").value("http://localhost:8080/oauth2/revoke"))
                    .andExpect(jsonPath("$.introspection_endpoint").value("http://localhost:8080/oauth2/introspect"))
                    .andExpect(jsonPath("$.introspection_endpoint_auth_methods_supported",
                            contains("client_secret_basic", "client_secret_post")))
                    .andExpect(jsonPath("$.code_challenge_methods_supported", contains("S256")))
                    .andExpect(jsonPath("$.scopes_supported", hasItem("orgs:read")))
                    .andExpect(content().string(not(containsString("device"))))
                    .andExpect(content().string(not(containsString("registration"))));
        }
        mockMvc.perform(get("/.well-known/openid-configuration"))
                .andExpect(jsonPath("$.end_session_endpoint").value("http://localhost:8080/connect/logout"));
        for (String path : List.of("/oauth2/device_authorization", "/connect/register", "/oauth2/par")) {
            int status = mockMvc.perform(post(path)).andReturn().getResponse().getStatus();
            assertTrue(status == 401 || status == 404, path + " gave " + status);
        }
    }

    @Test
    void testLetsBrowserApplicationsOnAnyOriginExchangeTokensWithoutCookies() throws Exception {
        mockMvc.perform(options("/oauth2/token").header(HttpHeaders.ORIGIN, "https://acme.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "*"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
        mockMvc.perform(options("/api/public/auth/browser-session").header(HttpHeaders.ORIGIN, "https://acme.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")).andExpect(status().isForbidden());
    }

    // ----- Helpers -----

    private String register(String clientId, OAuthClientType type, boolean firstParty, List<String> scopes) {
        List<String> grants = scopes.contains("offline_access")
                ? List.of("authorization_code", "refresh_token")
                : type == OAuthClientType.CONFIDENTIAL
                        ? List.of("authorization_code", "client_credentials") : List.of("authorization_code");
        return clientService.register(userId, new RegisterOAuthClientRequest(clientId, "App " + clientId, type,
                List.of(CALLBACK), List.of(), Set.copyOf(grants), Set.copyOf(scopes), Set.of("authlyn-api"),
                firstParty, null, null))
                .clientSecret();
    }

    private void disable(String clientId) {
        clientService.update(userId, clientId,
                new UpdateOAuthClientRequest(null, null, null, null, false, null, null));
    }

    private void setRole(PlatformRole role) {
        UserEntity user = users.findById(userId).orElseThrow();
        user.setPlatformRole(role);
        users.save(user);
    }

    private void allowSignOutTo(String uri) {
        clientService.update(userId, "acme",
                new UpdateOAuthClientRequest(null, null, List.of(uri), null, null, null, null));
    }

    private MockHttpServletResponse signOut(Cookie cookie, Map<String, String> parameters) throws Exception {
        MockHttpServletRequestBuilder request = get("/connect/logout");
        parameters.forEach(request::queryParam);
        return mockMvc.perform(cookie == null ? request : request.cookie(cookie))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse();
    }

    private ResultActions revoke(String token, String clientId) throws Exception {
        return mockMvc.perform(post("/oauth2/revoke").param("token", token).param("client_id", clientId));
    }

    private ResultActions introspect(String token, String secret) throws Exception {
        return mockMvc.perform(post("/oauth2/introspect").param("token", token).with(basic("server", secret)))
                .andExpect(status().isOk());
    }

    private void addUser(String email) {
        UserEntity other = new UserEntity();
        other.setId(UUID.randomUUID());
        other.setEmail(email);
        other.setPasswordHash(passwordEncoder.encode(PASSWORD));
        other.setCreatedAt(Instant.now());
        other.setUpdatedAt(Instant.now());
        users.save(other);
    }

    /** What Authlyn's own frontend sends. */
    private String ownToken(String email) throws Exception {
        return "Bearer " + body(mockMvc.perform(post("/api/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isOk())).get("accessToken").asString();
    }

    private Cookie signIn() throws Exception {
        return signIn(EMAIL);
    }

    private Cookie signIn(String email) throws Exception {
        return signInResponse(email).getCookie("AUTHLYN_AS");
    }

    private MockHttpServletResponse signInResponse() throws Exception {
        return signInResponse(EMAIL);
    }

    private MockHttpServletResponse signInResponse(String email) throws Exception {
        return mockMvc.perform(post("/api/public/auth/browser-session").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andExpect(status().isNoContent()).andReturn().getResponse();
    }

    /** A good request from acme, with some parameters changed, or removed if they are empty. */
    private static URI authorizeUri(Map<String, String> changes) throws Exception {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("response_type", "code");
        parameters.put("client_id", "acme");
        parameters.put("redirect_uri", CALLBACK);
        parameters.put("scope", "openid profile");
        parameters.put("state", "app-state");
        parameters.put("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII))));
        parameters.put("code_challenge_method", "S256");
        parameters.putAll(changes);
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/oauth2/authorize");
        parameters.forEach((name, value) -> {
            if (!value.isEmpty()) {
                uri.queryParam(name, UriUtils.encode(value, StandardCharsets.UTF_8));
            }
        });
        return uri.build(true).toUri();
    }

    private ResultActions consent(Cookie cookie, String consentPage, String... scopes) throws Exception {
        MockHttpServletRequestBuilder form = post("/oauth2/authorize")
                .param("client_id", parameter(consentPage, "client_id"))
                .param("state", parameter(consentPage, "state"));
        if (scopes.length > 0) {
            form.param("scope", scopes);
        }
        return mockMvc.perform(cookie == null ? form : form.cookie(cookie));
    }

    /** Goes through the permission page if it comes up. */
    private String codeFrom(Cookie cookie, Map<String, String> changes) throws Exception {
        String location = redirectOf(mockMvc.perform(get(authorizeUri(changes)).cookie(cookie)));
        if (location.contains("/oauth/consent")) {
            location = redirectOf(consent(cookie, location, parameter(location, "scope").split(" ")));
        }
        assertTrue(location.startsWith(CALLBACK + "?code="), location);
        return parameter(location, "code");
    }

    private JsonNode tokensFor(String scope) throws Exception {
        return exchange(codeFrom(signIn(), Map.of("scope", scope)));
    }

    private JsonNode exchange(String code) throws Exception {
        return body(token(codeForm(code)).andExpect(status().isOk()));
    }

    private static Map<String, String> codeForm(String code) {
        return new LinkedHashMap<>(Map.of("grant_type", "authorization_code", "client_id", "acme", "code", code,
                "redirect_uri", CALLBACK, "code_verifier", VERIFIER));
    }

    private static Map<String, String> refreshForm(JsonNode tokens, String clientId) {
        return new LinkedHashMap<>(Map.of("grant_type", "refresh_token", "client_id", clientId,
                "refresh_token", tokens.get("refresh_token").asString()));
    }

    private ResultActions refresh(JsonNode tokens, String clientId) throws Exception {
        return token(refreshForm(tokens, clientId));
    }

    private ResultActions token(Map<String, String> form) throws Exception {
        return mockMvc.perform(form(form));
    }

    private static MockHttpServletRequestBuilder form(Map<String, String> form) {
        MockHttpServletRequestBuilder request =
                post("/oauth2/token").contentType(MediaType.APPLICATION_FORM_URLENCODED);
        form.forEach(request::param);
        return request;
    }

    private static RequestPostProcessor basic(String id, String secret) {
        return SecurityMockMvcRequestPostProcessors.httpBasic(id, secret);
    }

    private static String redirectOf(ResultActions result) throws Exception {
        return result.andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
    }

    private static String parameter(String uri, String name) {
        String value = UriComponentsBuilder.fromUriString(uri).build().getQueryParams().getFirst(name);
        return value == null ? null : UriUtils.decode(value.replace("+", "%20"), StandardCharsets.UTF_8);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private Jwt decode(JsonNode tokens, String name) throws Exception {
        return NimbusJwtDecoder.withPublicKey(rsaKeyService.getPublicKey()).build().decode(tokens.get(name).asString());
    }

    private static String bearer(JsonNode tokens) {
        return "Bearer " + tokens.get("access_token").asString();
    }
}
