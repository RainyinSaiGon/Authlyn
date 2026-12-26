package com.authlyn.modules.identity.authserver;

import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Repository;

import com.authlyn.modules.identity.domain.OAuthClient;
import com.authlyn.modules.identity.repository.OAuthClientRepository;
import com.authlyn.shared.security.jwt.AuthlynJwtProperties;

import java.time.Duration;

/** The registered applications as the authorization server sees them: without the disabled ones. */
@Repository
public class SignInClientRepository implements RegisteredClientRepository {

    static final Duration AUTHORIZATION_CODE_LIFETIME = Duration.ofMinutes(5);

    private final OAuthClientRepository clients;
    private final AuthlynJwtProperties properties;

    public SignInClientRepository(OAuthClientRepository clients, AuthlynJwtProperties properties) {
        this.clients = clients;
        this.properties = properties;
    }

    /** Every request names its application by client id, so leaving out disabled ones here stops them all. */
    @Override
    public RegisteredClient findByClientId(String clientId) {
        return clients.findByClientId(clientId)
                .filter(OAuthClient::enabled)
                .map(client -> withLifetimes(client.registration()))
                .orElse(null);
    }

    /** Used only to read stored authorizations, which must still be readable once their application is disabled. */
    @Override
    public RegisteredClient findById(String id) {
        return clients.findRegistrationById(id).map(this::withLifetimes).orElse(null);
    }

    /**
     * Spring saves an application only to re-hash its secret after the bcrypt strength changed. Secrets are
     * random, so the strength doesn't matter, and applications change only through {@code OAuthClientService}.
     */
    @Override
    public void save(RegisteredClient registeredClient) {
        // Nothing to do.
    }

    private RegisteredClient withLifetimes(RegisteredClient registration) {
        return RegisteredClient.from(registration)
                .tokenSettings(TokenSettings.withSettings(registration.getTokenSettings().getSettings())
                        .authorizationCodeTimeToLive(AUTHORIZATION_CODE_LIFETIME)
                        .accessTokenTimeToLive(Duration.ofMinutes(properties.getAccessTokenMinutes()))
                        .refreshTokenTimeToLive(Duration.ofDays(properties.getRefreshTokenDays()))
                        .build())
                .build();
    }
}
