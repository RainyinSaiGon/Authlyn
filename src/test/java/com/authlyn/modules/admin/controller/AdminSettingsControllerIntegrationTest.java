package com.authlyn.modules.admin.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.authlyn.shared.mail.MailService;
import com.authlyn.shared.ratelimit.LoginAttemptLimiter;
import com.authlyn.shared.security.state.RedisSessionStateService;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authlyn-admin-settings-it;MODE=PostgreSQL;NON_KEYWORDS=KEY;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.security.oauth2.client.registration.google.client-id=google-id",
        "spring.security.oauth2.client.registration.google.client-secret=SECRET-google",
        "spring.security.oauth2.client.registration.github.client-id=github-id",
        "spring.security.oauth2.client.registration.github.client-secret=SECRET-github",
        "authlyn.security.mfa-encryption-key=" + AdminSettingsControllerIntegrationTest.MFA_KEY,
        "authlyn.security.trusted-proxy-cidrs=10.0.0.0/8, 127.0.0.1",
        "authlyn.mail.enabled=true",
        "authlyn.mail.from=Authlyn <no-reply@example.com>",
        "authlyn.jwt.access-token-minutes=7"
})
class AdminSettingsControllerIntegrationTest {

    static final String MFA_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @Autowired private WebApplicationContext context;
    @MockitoBean private RedisSessionStateService redisSessionStateService;
    @MockitoBean private StringRedisTemplate redisTemplate;
    @MockitoBean private MailService mailService;
    @MockitoBean private LoginAttemptLimiter loginAttemptLimiter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(SecurityMockMvcConfigurers.springSecurity()).build();
    }

    @Test
    void testAdminSeesTheConfigurationWithoutItsSecrets() throws Exception {
        mockMvc.perform(get("/api/admin/settings").with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_admin"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signInProviders", contains("github", "google")))
                .andExpect(jsonPath("$.trustedProxies", contains("10.0.0.0/8", "127.0.0.1")))
                .andExpect(jsonPath("$.twoStepSignIn").value(true))
                .andExpect(jsonPath("$.emailFrom").value("Authlyn <no-reply@example.com>"))
                .andExpect(jsonPath("$.temporarySigningKey").value(true))
                .andExpect(jsonPath("$.accessTokenMinutes").value(7))
                .andExpect(content().string(not(containsString("SECRET"))))
                .andExpect(content().string(not(containsString(MFA_KEY))));
    }

    @Test
    void testOtherUsersAreRefused() throws Exception {
        mockMvc.perform(get("/api/admin/settings").with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_orgs:read"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/settings")).andExpect(status().isUnauthorized());
    }
}
