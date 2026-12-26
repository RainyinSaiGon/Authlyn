package com.authlyn.shared.security.oauth2;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

import com.authlyn.modules.identity.authserver.BrowserSessionService;
import com.authlyn.modules.identity.domain.IdentityEntity;
import com.authlyn.modules.identity.domain.SignInMethod;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.mfa.MfaChallengeService;
import com.authlyn.modules.identity.repository.IdentityJpaRepository;
import com.authlyn.modules.identity.repository.SessionJpaRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;
import com.authlyn.modules.identity.service.OAuthLoginCodeService;
import com.authlyn.modules.platform.service.AuditLogService;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OAuth2LoginSuccessHandlerTest {

    private static final String REDIRECT = "http://localhost:5173/oauth/callback";

    private UserJpaRepository userRepository;
    private IdentityJpaRepository identityRepository;
    private SessionJpaRepository sessionRepository;
    private OAuthLoginCodeService loginCodeService;
    private BrowserSessionService browserSessionService;
    private final MfaChallengeService mfaChallenges = mock(MfaChallengeService.class);
    private OAuth2LoginSuccessHandler handler;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserJpaRepository.class);
        identityRepository = mock(IdentityJpaRepository.class);
        sessionRepository = mock(SessionJpaRepository.class);
        loginCodeService = mock(OAuthLoginCodeService.class);
        browserSessionService = mock(BrowserSessionService.class);
        handler = new OAuth2LoginSuccessHandler(userRepository, identityRepository, sessionRepository,
                loginCodeService, browserSessionService, mfaChallenges, mock(AuditLogService.class),
                new AuthlynJwtProperties(), REDIRECT);

        when(identityRepository.findByProviderAndProviderUserId(any(), any())).thenReturn(Optional.empty());
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(sessionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(loginCodeService.issueCode(any(), any())).thenReturn("one-time-code");
    }

    @Test
    void testRedirectCarriesOnlyAOneTimeCodeNeverTokens() throws Exception {
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.empty());

        String redirect = login("google", attrs("g-1", "new@example.com", true));

        assertEquals(REDIRECT + "?code=one-time-code", redirect);
        assertFalse(redirect.contains("access_token"));
        assertFalse(redirect.contains("refresh_token"));
    }

    @Test
    void testALoginForAnotherApplicationGoesBackToItsRequest() throws Exception {
        UserEntity user = user("alice@example.com", true);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        MockHttpServletRequest browser = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        startLogin(browser, "client_id=acme&redirect_uri=https%3A%2F%2Facme.example%2Fcb");

        String redirect = login(browser, "google", attrs("g-4", "alice@example.com", true));

        assertEquals("http://localhost:8080/oauth2/authorize?client_id=acme&redirect_uri=https%3A%2F%2Facme.example%2Fcb",
                redirect);
        verify(browserSessionService).start(eq(user.getId()), eq(SignInMethod.FEDERATED), any(), any());
        verify(loginCodeService, never()).issueCode(any(), any());
    }

    @Test
    void testAUserWithTwoStepSignInIsNotSignedInYet() throws Exception {
        UserEntity user = user("alice@example.com", true);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(mfaChallenges.isRequiredFor(user.getId())).thenReturn(true);
        when(loginCodeService.issueCodeForSecondStep(user.getId())).thenReturn("second-step-code");
        MockHttpServletRequest browser = new MockHttpServletRequest("GET", "/oauth2/authorization/google");

        assertEquals(REDIRECT + "?code=second-step-code", login("google", attrs("g-6", "alice@example.com", true)));
        startLogin(browser, "client_id=acme&scope=openid%20email");
        assertEquals(REDIRECT + "?code=second-step-code&flow=oauth&request=client_id%3Dacme%26scope%3Dopenid%2520email",
                login(browser, "google", attrs("g-6", "alice@example.com", true)));

        verify(sessionRepository, never()).save(any());
        verify(browserSessionService, never()).start(any(), any(), any(), any());
    }

    @Test
    void testAnAbandonedLoginForAnotherApplicationDoesNotAffectTheNextOne() throws Exception {
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user("alice@example.com", true)));
        MockHttpServletRequest browser = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        startLogin(browser, "client_id=acme");
        startLogin(browser, null);

        assertEquals(REDIRECT + "?code=one-time-code",
                login(browser, "google", attrs("g-5", "alice@example.com", true)));
    }

    @Test
    void testUnverifiedProviderEmailMatchingAnExistingAccountIsRefused() throws Exception {
        UserEntity victim = user("victim@example.com", true);
        when(userRepository.findByEmail("victim@example.com")).thenReturn(Optional.of(victim));

        // GitHub's /user endpoint sends no email_verified claim, so the email is unverified.
        String redirect = login("github", attrs("gh-attacker", "victim@example.com", null));

        assertEquals(REDIRECT + "?error=" + OAuth2LoginSuccessHandler.ERROR_ACCOUNT_LINK_REQUIRED, redirect);
        verify(identityRepository, never()).save(any());
        verify(loginCodeService, never()).issueCode(any(), any());
    }

    @Test
    void testVerifiedEmailDoesNotLinkOntoAnAccountWhoseEmailIsUnverified() throws Exception {
        when(userRepository.findByEmail("someone@example.com"))
                .thenReturn(Optional.of(user("someone@example.com", false)));

        String redirect = login("google", attrs("g-2", "someone@example.com", true));

        assertTrue(redirect.contains("error=" + OAuth2LoginSuccessHandler.ERROR_ACCOUNT_LINK_REQUIRED));
        verify(identityRepository, never()).save(any());
    }

    @Test
    void testVerifiedEmailLinksToAVerifiedAccount() throws Exception {
        UserEntity existing = user("alice@example.com", true);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(existing));

        String redirect = login("google", attrs("g-3", "Alice@Example.com", true));

        assertTrue(redirect.endsWith("?code=one-time-code"));
        ArgumentCaptor<IdentityEntity> identity = ArgumentCaptor.forClass(IdentityEntity.class);
        verify(identityRepository).save(identity.capture());
        assertEquals(existing.getId(), identity.getValue().getUserId());
        verify(loginCodeService).issueCode(eq(existing.getId()), any());
    }

    @Test
    void testNewAccountFromUnverifiedEmailDoesNotClaimTheAddress() throws Exception {
        when(userRepository.findByEmail("free@example.com")).thenReturn(Optional.empty());

        login("github", attrs("gh-2", "free@example.com", null));

        ArgumentCaptor<UserEntity> saved = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).save(saved.capture());
        assertEquals("", saved.getValue().getEmail());
        assertFalse(saved.getValue().isEmailVerified());
    }

    @Test
    void testKnownIdentitySignsInAsItsLinkedUser() throws Exception {
        UserEntity existing = user("bob@example.com", true);
        IdentityEntity identity = new IdentityEntity();
        identity.setUserId(existing.getId());
        when(identityRepository.findByProviderAndProviderUserId("google", "g-4")).thenReturn(Optional.of(identity));
        when(userRepository.findById(existing.getId())).thenReturn(Optional.of(existing));

        String redirect = login("google", attrs("g-4", "bob@example.com", true));

        assertTrue(redirect.endsWith("?code=one-time-code"));
        verify(loginCodeService).issueCode(eq(existing.getId()), any());
        verify(identityRepository, never()).save(any());
    }

    private static void startLogin(MockHttpServletRequest browser, String authorizeQuery) {
        browser.setServletPath(browser.getRequestURI());
        browser.removeParameter("request");
        if (authorizeQuery != null) {
            browser.addParameter("request", authorizeQuery);
        }
        ClientRegistration google = CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId("id").build();
        assertNotNull(new ResumableLoginRequestResolver(new InMemoryClientRegistrationRepository(google)).resolve(browser));
    }

    private String login(String provider, Map<String, Object> attributes) throws Exception {
        return login(new MockHttpServletRequest(), provider, attributes);
    }

    private String login(MockHttpServletRequest request, String provider, Map<String, Object> attributes)
            throws Exception {
        DefaultOAuth2User principal = new DefaultOAuth2User(
                List.of(new SimpleGrantedAuthority("ROLE_USER")), attributes, "sub");
        OAuth2AuthenticationToken token = new OAuth2AuthenticationToken(principal, principal.getAuthorities(), provider);
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(request, response, token);
        String redirect = response.getRedirectedUrl();
        assertNotEquals(null, redirect);
        return redirect;
    }

    private static Map<String, Object> attrs(String sub, String email, Boolean emailVerified) {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("sub", sub);
        attributes.put("email", email);
        if (emailVerified != null) {
            attributes.put("email_verified", emailVerified);
        }
        return attributes;
    }

    private static UserEntity user(String email, boolean verified) {
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail(email);
        user.setEmailVerified(verified);
        return user;
    }
}
