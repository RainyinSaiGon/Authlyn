package com.authlyn.modules.identity.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import com.authlyn.modules.identity.domain.OAuthClient;

/**
 * Reads and writes {@code oauth2_registered_client} together with {@code oauth_client_metadata}.
 * It returns disabled applications too; the authorization server uses {@code SignInClientRepository},
 * which leaves them out.
 */
@Repository
public class OAuthClientRepository {

    private static final String SELECT_METADATA =
            "SELECT client_id, first_party, enabled, audiences, logo_uri, homepage_uri FROM oauth_client_metadata";

    private final JdbcClient jdbc;
    private final Registrations registrations;

    public OAuthClientRepository(JdbcOperations jdbcOperations) {
        this.jdbc = JdbcClient.create(jdbcOperations);
        this.registrations = new Registrations(jdbcOperations);
    }

    public List<OAuthClient> findAll() {
        Map<String, Metadata> metadata = jdbc.sql(SELECT_METADATA).query(OAuthClientRepository::readMetadata).stream()
                .collect(Collectors.toMap(Metadata::clientId, Function.identity()));
        return registrations.findAll().stream()
                .filter(registration -> metadata.containsKey(registration.getClientId()))
                .map(registration -> metadata.get(registration.getClientId()).with(registration))
                .toList();
    }

    public Optional<OAuthClient> findByClientId(String clientId) {
        return find(SELECT_METADATA + " WHERE client_id = ?", clientId);
    }

    /** Also locks it until the transaction ends. {@link #update} writes every column, so lock before changing any. */
    public Optional<OAuthClient> findByClientIdForUpdate(String clientId) {
        return find(SELECT_METADATA + " WHERE client_id = ? FOR UPDATE", clientId);
    }

    public Optional<RegisteredClient> findRegistrationById(String id) {
        return Optional.ofNullable(registrations.findById(id));
    }

    private Optional<OAuthClient> find(String sql, String clientId) {
        return jdbc.sql(sql).param(clientId).query(OAuthClientRepository::readMetadata).optional()
                .map(metadata -> metadata.with(registrations.findByClientId(clientId)));
    }

    /** Fails with a {@code DuplicateKeyException} when the client id is taken. */
    public void insert(OAuthClient client) {
        try {
            registrations.save(client.registration());
        } catch (IllegalArgumentException taken) {
            // Spring's repository looks for the id itself before inserting.
            throw new DuplicateKeyException("Client id is taken", taken);
        }
        jdbc.sql("""
                INSERT INTO oauth_client_metadata (client_id, first_party, enabled, audiences, logo_uri, homepage_uri)
                VALUES (?, ?, ?, ?, ?, ?)""")
                .params(client.registration().getClientId(), client.firstParty(), client.enabled(),
                        String.join(",", client.audiences()), client.logoUri(), client.homepageUri())
                .update();
    }

    public void update(OAuthClient client) {
        registrations.save(client.registration());
        jdbc.sql("""
                UPDATE oauth_client_metadata
                SET first_party = ?, enabled = ?, audiences = ?, logo_uri = ?, homepage_uri = ? WHERE client_id = ?""")
                .params(client.firstParty(), client.enabled(), String.join(",", client.audiences()),
                        client.logoUri(), client.homepageUri(), client.registration().getClientId())
                .update();
    }

    public boolean delete(String clientId) {
        return jdbc.sql("DELETE FROM oauth2_registered_client WHERE client_id = ?").param(clientId).update() > 0;
    }

    private static Metadata readMetadata(ResultSet row, int rowNumber) throws SQLException {
        return new Metadata(row.getString("client_id"), row.getBoolean("first_party"), row.getBoolean("enabled"),
                row.getString("audiences"), row.getString("logo_uri"), row.getString("homepage_uri"));
    }

    private record Metadata(String clientId, boolean firstParty, boolean enabled, String audiences,
                            String logoUri, String homepageUri) {

        OAuthClient with(RegisteredClient registration) {
            return new OAuthClient(registration, firstParty, enabled,
                    StringUtils.commaDelimitedListToSet(audiences), logoUri, homepageUri);
        }
    }

    /** Spring's repository can't list, but its row mapper can be reused. */
    private static final class Registrations extends JdbcRegisteredClientRepository {

        Registrations(JdbcOperations jdbcOperations) {
            super(jdbcOperations);
        }

        List<RegisteredClient> findAll() {
            return getJdbcOperations().query("SELECT * FROM oauth2_registered_client ORDER BY client_name, client_id",
                    getRegisteredClientRowMapper());
        }
    }
}
