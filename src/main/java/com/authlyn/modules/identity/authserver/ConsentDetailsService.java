package com.authlyn.modules.identity.authserver;

import java.util.Arrays;
import java.util.List;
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
                ScopeDescription.of(requested),
                given == null ? List.of() : given.getScopes().stream().sorted().toList());
    }
}
