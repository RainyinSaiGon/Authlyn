-- Applications that can use Authlyn for sign-in.

-- Spring Authorization Server's standard table, with time zones as it asks for on Postgres. Its three list
-- columns are TEXT instead of VARCHAR(1000), so that long redirect URIs fit, and client_id is unique.
CREATE TABLE oauth2_registered_client (
    id VARCHAR(100) PRIMARY KEY,
    client_id VARCHAR(100) NOT NULL UNIQUE,
    client_id_issued_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    client_secret VARCHAR(200),
    client_secret_expires_at TIMESTAMP WITH TIME ZONE,
    client_name VARCHAR(200) NOT NULL,
    client_authentication_methods VARCHAR(1000) NOT NULL,
    authorization_grant_types VARCHAR(1000) NOT NULL,
    redirect_uris TEXT,
    post_logout_redirect_uris TEXT,
    scopes TEXT NOT NULL,
    client_settings VARCHAR(2000) NOT NULL,
    token_settings VARCHAR(2000) NOT NULL
);

-- What Authlyn knows about an application that Spring's table has no column for.
CREATE TABLE oauth_client_metadata (
    client_id VARCHAR(100) PRIMARY KEY REFERENCES oauth2_registered_client(client_id) ON DELETE CASCADE,
    first_party BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    audiences TEXT NOT NULL,
    logo_uri VARCHAR(2000),
    homepage_uri VARCHAR(2000)
);
