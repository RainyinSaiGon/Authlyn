-- Marks platform administrators (not organization admins, which are an org_members status).

ALTER TABLE users
    ADD COLUMN platform_role VARCHAR(16) NOT NULL DEFAULT 'user';

ALTER TABLE users
    ADD CONSTRAINT ck_users_platform_role CHECK (platform_role IN ('user', 'admin'));
