-- Two-step sign-in with an authenticator app (TOTP) and one-time recovery codes.

-- One app per user. Without confirmed_at it is still being set up, and sign-in doesn't ask for it.
CREATE TABLE mfa_totp_factors (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    -- AES-GCM with AUTHLYN_MFA_ENCRYPTION_KEY, base64.
    encrypted_secret VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    confirmed_at TIMESTAMP WITH TIME ZONE,
    -- The 30-second step of the last accepted code, so that no code works twice.
    last_used_step BIGINT
);

CREATE TABLE mfa_recovery_codes (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_mfa_recovery_codes_user_id ON mfa_recovery_codes(user_id);

-- Whether the user also passed the second step when this session started.
ALTER TABLE sessions
    ADD COLUMN multi_factor BOOLEAN NOT NULL DEFAULT FALSE;
