package com.authlyn.modules.identity.authserver;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.authlyn.modules.identity.domain.OAuthClient;
import com.authlyn.modules.identity.domain.SessionEntity;
import com.authlyn.modules.identity.domain.UserEntity;
import com.authlyn.modules.identity.repository.OAuthClientRepository;
import com.authlyn.modules.identity.repository.UserJpaRepository;

/** What the permission page shows. Spring checks the answer itself, so nothing here is a security decision. */
@Service
public class ConsentDetailsService {

    private static final Map<String, String> DESCRIPTIONS = descriptions();

    private final OAuthClientRepository clients;
    private final UserJpaRepository users;
    private final OAuth2AuthorizationConsentService consents;

    public ConsentDetailsService(OAuthClientRepository clients, UserJpaRepository users,
                                 OAuth2AuthorizationConsentService consents) {
        this.clients = clients;
        this.users = users;
        this.consents = consents;
    }

    public ConsentDetailsResponse get(String clientId, String scope, Optional<SessionEntity> session) {
        OAuthClient client = clients.findByClientId(clientId).filter(OAuthClient::enabled)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Client not found"));
        Set<String> requested = Set.copyOf(Arrays.asList(scope.split(" ")));

        OAuth2AuthorizationConsent given = session.map(s -> consents.findById(
                client.registration().getId(), s.getUserId().toString())).orElse(null);
        return new ConsentDetailsResponse(
                new ConsentDetailsResponse.Client(clientId, client.registration().getClientName(),
                        client.logoUri(), client.homepageUri()),
                session.flatMap(s -> users.findById(s.getUserId())).map(UserEntity::getEmail).orElse(null),
                DESCRIPTIONS.entrySet().stream()
                        .filter(known -> requested.contains(known.getKey()))
                        .map(known -> new ConsentDetailsResponse.RequestedScope(known.getKey(), known.getValue()))
                        .toList(),
                given == null ? List.of() : given.getScopes().stream().sorted().toList());
    }

    /** In the order the page lists them. */
    private static Map<String, String> descriptions() {
        Map<String, String> descriptions = new LinkedHashMap<>();
        descriptions.put("openid", "Know which Authlyn account is yours");
        descriptions.put("profile", "See your name");
        descriptions.put("email", "See your email address");
        descriptions.put("orgs:read", "See your organizations, members and roles");
        descriptions.put("orgs:write", "Create organizations, and manage members and roles where you are an admin");
        descriptions.put("admin", "Manage the whole Authlyn platform as you");
        descriptions.put("offline_access", "Keep this access while you are not using the app");
        return descriptions;
    }
}
