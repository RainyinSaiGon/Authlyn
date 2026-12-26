-- Signing users in to other applications: the browser session, the authorizations and the consents.

-- How the user proved who they are ('pwd' or 'fed'); unknown for sessions started before this migration.
ALTER TABLE sessions
    ADD IF NOT EXISTS sign_in_method VARCHAR(20);

-- SHA-256 of the AUTHLYN_AS cookie, for sessions that were started to sign in to another application.
ALTER TABLE sessions
    ADD IF NOT EXISTS browser_token_hash VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS uq_sessions_browser_token_hash ON sessions(browser_token_hash);

-- Spring Authorization Server's standard table, with time zones and TEXT instead of BLOB as it asks for on
-- Postgres. Token values are SHA-256 hashes and principal_name is the user id. Authlyn adds the last two columns.
CREATE TABLE oauth2_authorization (
    id VARCHAR(100) PRIMARY KEY,
    registered_client_id VARCHAR(100) NOT NULL REFERENCES oauth2_registered_client(id) ON DELETE CASCADE,
    principal_name VARCHAR(200) NOT NULL,
    authorization_grant_type VARCHAR(100) NOT NULL,
    authorized_scopes TEXT,
    attributes TEXT,
    state VARCHAR(500),
    authorization_code_value TEXT,
    authorization_code_issued_at TIMESTAMP WITH TIME ZONE,
    authorization_code_expires_at TIMESTAMP WITH TIME ZONE,
    authorization_code_metadata TEXT,
    access_token_value TEXT,
    access_token_issued_at TIMESTAMP WITH TIME ZONE,
    access_token_expires_at TIMESTAMP WITH TIME ZONE,
    access_token_metadata TEXT,
    access_token_type VARCHAR(100),
    access_token_scopes TEXT,
    oidc_id_token_value TEXT,
    oidc_id_token_issued_at TIMESTAMP WITH TIME ZONE,
    oidc_id_token_expires_at TIMESTAMP WITH TIME ZONE,
    oidc_id_token_metadata TEXT,
    refresh_token_value TEXT,
    refresh_token_issued_at TIMESTAMP WITH TIME ZONE,
    refresh_token_expires_at TIMESTAMP WITH TIME ZONE,
    refresh_token_metadata TEXT,
    user_code_value TEXT,
    user_code_issued_at TIMESTAMP WITH TIME ZONE,
    user_code_expires_at TIMESTAMP WITH TIME ZONE,
    user_code_metadata TEXT,
    device_code_value TEXT,
    device_code_issued_at TIMESTAMP WITH TIME ZONE,
    device_code_expires_at TIMESTAMP WITH TIME ZONE,
    device_code_metadata TEXT,
    session_id UUID REFERENCES sessions(id) ON DELETE CASCADE,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX idx_oauth2_authorization_principal ON oauth2_authorization(principal_name);
CREATE INDEX idx_oauth2_authorization_client ON oauth2_authorization(registered_client_id);
CREATE INDEX idx_oauth2_authorization_session ON oauth2_authorization(session_id);
CREATE INDEX idx_oauth2_authorization_state ON oauth2_authorization(state);
CREATE INDEX idx_oauth2_authorization_code ON oauth2_authorization(authorization_code_value);
CREATE INDEX idx_oauth2_authorization_access_token ON oauth2_authorization(access_token_value);
CREATE INDEX idx_oauth2_authorization_refresh_token ON oauth2_authorization(refresh_token_value);

-- Refresh tokens that were already exchanged. Seeing one again means it was stolen, so its authorization ends.
CREATE TABLE oauth2_used_refresh_token (
    token_hash VARCHAR(100) PRIMARY KEY,
    authorization_id VARCHAR(100) NOT NULL REFERENCES oauth2_authorization(id) ON DELETE CASCADE
);

CREATE INDEX idx_oauth2_used_refresh_token_authorization ON oauth2_used_refresh_token(authorization_id);

-- What each user allowed each application to do: Spring's standard table, plus granted_at.
CREATE TABLE oauth2_authorization_consent (
    registered_client_id VARCHAR(100) NOT NULL REFERENCES oauth2_registered_client(id) ON DELETE CASCADE,
    principal_name VARCHAR(200) NOT NULL,
    authorities TEXT NOT NULL,
    granted_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (registered_client_id, principal_name)
);

CREATE INDEX idx_oauth2_consent_principal ON oauth2_authorization_consent(principal_name);
