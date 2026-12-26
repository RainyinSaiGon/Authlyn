# Database

This document defines the canonical PostgreSQL schema contract for Authlyn and the intended ownership of each table.

Migration SQL files remain the implementation source of truth. This document describes intent, module boundaries, and invariants that implementation tasks must preserve.

## 0. Baseline and Conventions

- Current migrations:
  - `src/main/resources/db/migration/V1__init_authlyn_schema.sql`
  - `src/main/resources/db/migration/V2__sessions_expiry_and_revoke_reason.sql`
  - `src/main/resources/db/migration/V3__password_reset_tokens.sql`
  - `src/main/resources/db/migration/V4__chatbot_schema.sql`
  - `src/main/resources/db/migration/V5__platform_role.sql`
  - `src/main/resources/db/migration/V6__email_verification_tokens.sql`
  - `src/main/resources/db/migration/V7__audit_logs_target_index.sql`
  - `src/main/resources/db/migration/V8__oauth_clients.sql`
  - `src/main/resources/db/migration/V9__oauth_authorizations.sql`
- Target database: PostgreSQL 18+
- Primary key strategy: `UUID` with `gen_random_uuid()`
- Timestamp strategy: `TIMESTAMPTZ` in UTC
- Soft-delete pattern (where used): `deleted_at`
- Security pattern for secrets/tokens: store hashes/fingerprints, never raw secret material

## 1. Current Tables and Intended Ownership

| Table | Owning module | Primary purpose | Primary writers |
| --- | --- | --- | --- |
| `users` | `modules.identity` | Core account profile and auth identity root | signup/profile/identity services |
| `oauth2_registered_client` | `modules.identity` | Applications that can use Authlyn for sign-in: Spring Authorization Server's standard table, with `client_id` unique and the URI and scope lists as `TEXT` | `OAuthClientService` |
| `oauth_client_metadata` | `modules.identity` | What Spring's table has no column for: `first_party`, `enabled`, `audiences` (comma-separated), `logo_uri`, `homepage_uri`. `client_id` is the PK and an FK with cascade delete. The name, type and creation time come from Spring's table | `OAuthClientService` |
| `oauth2_authorization` | `modules.identity` | One application's access for one user: Spring Authorization Server's standard table, plus `session_id` and `created_at`. `session_id` is empty for a service's own token. `principal_name` is the user id (the client id for a service), and code, access and refresh token values are SHA-256 hashes | `SessionAuthorizationService` |
| `oauth2_used_refresh_token` | `modules.identity` | Hashes of refresh tokens an application already exchanged, to notice stolen ones | `SessionAuthorizationService` |
| `oauth2_authorization_consent` | `modules.identity` | What a user allowed an application to do: Spring's standard table, plus `granted_at`. `consents` below is for privacy and legal consent, not for this | Spring's `JdbcOAuth2AuthorizationConsentService` |
| `mfa_totp_factors` | `modules.identity` | Authenticator app of a user (`V10`) | `modules.identity.mfa` |
| `mfa_recovery_codes` | `modules.identity` | Recovery codes for two-step sign-in (`V10`) | `modules.identity.mfa` |
| `sessions` | `modules.identity` | User login sessions and device context | login/refresh/logout services |
| `refresh_tokens` | `modules.identity` | One-time refresh rotation chain | login/refresh/logout services |
| `identities` | `modules.federation` (with identity integration) | External provider links (social/enterprise) | federation identity-link service |
| `organizations` | `modules.organization` | Tenant/org root entity | organization service |
| `org_members` | `modules.organization` | User membership in organizations | membership/invite acceptance flows |
| `roles` | `modules.organization` | Org-scoped role definitions | role service |
| `permissions` | `modules.organization` (shared catalog) | Permission key registry | role/permission bootstrapping/admin |
| `role_permissions` | `modules.organization` | Many-to-many role-permission mapping | role service |
| `org_member_roles` | `modules.organization` | Many-to-many member-role assignments | membership/role assignment service |
| `invites` | `modules.organization` | Invite lifecycle for org access | invite service |
| `scim_mappings` | `modules.organization` / `modules.federation` | SCIM external group-to-role mapping | SCIM sync services |
| `api_keys` | `modules.apikey` | Programmatic access credentials | API key service |
| `audit_logs` | `modules.platform` (shared sink) | Security/audit event record | audit publisher + module event writers |
| `consents` | `modules.platform` / identity | User consent tracking | consent/privacy services |
| `webhooks` | `modules.webhook` | Webhook endpoint configuration | `WebhookService` |
| `webhook_deliveries` | `modules.webhook` | Events on their way and what came of them, kept 30 days | `WebhookService`, `WebhookDeliveryWorker` |

## 2. Key Referential Constraints

From the baseline migration:

- `org_members.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `org_members.user_id -> users.id` (`ON DELETE CASCADE`)
- `sessions.user_id -> users.id` (`ON DELETE CASCADE`)
- `sessions.org_id -> organizations.id` (`ON DELETE SET NULL`)
- `mfa_totp_factors.user_id` and `mfa_recovery_codes.user_id -> users.id` (`ON DELETE CASCADE`)
- `refresh_tokens.user_id -> users.id` (`ON DELETE CASCADE`)
- `refresh_tokens.session_id -> sessions.id` (`ON DELETE CASCADE`)
- `oauth2_authorization.session_id -> sessions.id` (`ON DELETE CASCADE`)
- `oauth2_authorization` and `oauth2_authorization_consent`: `registered_client_id -> oauth2_registered_client.id` (`ON DELETE CASCADE`)
- `oauth2_used_refresh_token.authorization_id -> oauth2_authorization.id` (`ON DELETE CASCADE`)
- `identities.user_id -> users.id` (`ON DELETE CASCADE`)
- `roles.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `role_permissions.role_id -> roles.id` (`ON DELETE CASCADE`)
- `role_permissions.permission_id -> permissions.id` (`ON DELETE CASCADE`)
- `org_member_roles.org_member_id -> org_members.id` (`ON DELETE CASCADE`)
- `org_member_roles.role_id -> roles.id` (`ON DELETE CASCADE`)
- `api_keys.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `api_keys.user_id -> users.id` (`ON DELETE SET NULL`)
- `audit_logs.org_id -> organizations.id` (`ON DELETE SET NULL`)
- `audit_logs.actor_user_id -> users.id` (`ON DELETE SET NULL`)
- `audit_logs.target_user_id -> users.id` (`ON DELETE SET NULL`)
- `consents.user_id -> users.id` (`ON DELETE CASCADE`)
- `consents.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `invites.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `invites.invited_by -> users.id` (`ON DELETE SET NULL`)
- `scim_mappings.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `scim_mappings.role_id -> roles.id` (`ON DELETE CASCADE`)
- `webhooks.org_id -> organizations.id` (`ON DELETE CASCADE`)
- `webhook_deliveries.webhook_id -> webhooks.id` (`ON DELETE CASCADE`)

## 3. Uniqueness and Identity Guarantees

- `users`: unique case-insensitive email (`uq_users_email_ci` on `lower(email)`)
- `organizations`: unique `slug`
- `org_members`: unique membership pair (`org_id`, `user_id`)
- `refresh_tokens`: unique `token_hash`
- `mfa_totp_factors`: one row per user (`user_id` is the primary key)
- `mfa_recovery_codes`: unique `code_hash`
- `sessions`: unique `browser_token_hash`
- `identities`: unique provider identity (`provider`, `provider_user_id`)
- `roles`: unique org role key (`org_id`, `key`)
- `permissions`: unique `key`
- `role_permissions`: composite PK (`role_id`, `permission_id`)
- `org_member_roles`: composite PK (`org_member_id`, `role_id`)
- `api_keys`: unique `key_hash`
- `invites`: unique `token_hash`
- `scim_mappings`: unique mapping (`org_id`, `external_group_id`)

## 4. Index Coverage and Intended Query Paths

### 4.1 Identity-critical indexes

- `idx_sessions_user_id`, `idx_sessions_org_id`, `idx_sessions_last_seen_at`, `idx_sessions_expires_at`
- `idx_refresh_tokens_user_id`, `idx_refresh_tokens_session_id`, `idx_refresh_tokens_expires_at`
- `uq_users_email_ci`
- `oauth2_authorization`: one index each on user, client, session, `state`, code, access token and refresh token

Expected hot reads:

- user lookup by normalized email
- active sessions by user
- refresh validation by token hash and expiry

### 4.2 Organization and policy indexes

- `idx_org_members_user_id`
- `idx_roles_org_id`
- `idx_invites_org_id`
- `idx_invites_email_ci`

Expected hot reads:

- organizations/memberships by user
- role catalog by org
- invite lookup by email and org

### 4.3 Platform indexes

- `idx_api_keys_org_id`, `idx_api_keys_user_id` (`V11`)
- `idx_audit_logs_org_id`, `idx_audit_logs_event_type`, `idx_audit_logs_created_at`, `idx_audit_logs_target_user_id_created_at`
- `idx_webhook_deliveries_webhook_id_created_at`, `idx_webhook_deliveries_due` (pending rows only), `idx_webhook_deliveries_created_at` (`V12`)

Expected hot reads:

- API key listing by org
- audit filtering by org/event/time range
- webhook retry queue by status

## 5. Lifecycle and State Alignment

### 5.1 Sessions and refresh tokens

- Session lifecycle details are defined in `docs/architecture/state-machine.md`.
- `sessions.expires_at` and `sessions.revoke_reason` are available for explicit expiry/revocation persistence.
- `sessions.sign_in_method` is `pwd` or `fed`, and empty for sessions older than `V9`. `sessions.browser_token_hash` is the hash of the `AUTHLYN_AS` cookie, only for sessions started to sign in to another application. `sessions.multi_factor` (`V10`) says whether the user also passed the second step.
- An application's authorization works only while its session is active. Finished ones older than a day are deleted when the same user signs in to an application again.
- Refresh token lifecycle and reuse detection rules are defined in `docs/architecture/state-machine.md`.
- `refresh_tokens.replaced_by_token_id`, `revoked_at`, and `reuse_detected` support rotation chain and abuse detection.

### 5.2 Revocation and expiration semantics

- Revocation fields (`revoked_at`, optional reason) indicate explicit invalidation.
- Expiry fields (`expires_at`) indicate time-based invalidation.
- Access decisions should treat revoked or expired rows as non-active.

### 5.3 Platform role

- `users.platform_role` (`V5`) is `VARCHAR(16) NOT NULL DEFAULT 'user'`, `CHECK (platform_role IN ('user','admin'))`. It marks platform admins and is separate from `org_members.status` and `roles`.

### 5.4 Two-step sign-in

- `mfa_totp_factors.confirmed_at` is empty until the user proves the app works; only then does sign-in ask for a code. `last_used_step` is the 30-second step of the newest accepted code, so no code works twice.
- `mfa_recovery_codes.used_at` marks a used code. Turning two-step sign-in off deletes both kinds of rows.

### 5.5 API keys

- A key belongs to a user; `org_id` is not used yet. Only the hash and the first 11 characters are stored.
- Revoking sets `revoked_at`. A key without an owner (`user_id` empty) does not work.

### 5.6 Webhooks

- `webhooks.org_id` is not used yet: webhooks belong to the platform.
- A delivery row is written in the transaction of the action it is about, and sent later (an outbox).
- A worker takes a delivery by raising `attempts` and moving `next_attempt_at` ahead in one update, so several instances never send it at the same time.

### 5.7 Soft delete usage

- `users` and `organizations` include `deleted_at` for soft-delete workflows.
- Related data cleanup is currently driven by FK delete behavior and future policy tasks.

## 6. Security and Privacy Notes

- `password_hash`, `token_hash`, `key_hash`, and `secret_hash` are hashed artifacts; raw values must not be persisted.
- `mfa_totp_factors.encrypted_secret` is encrypted (AES-GCM) with `AUTHLYN_MFA_ENCRYPTION_KEY`, because checking a code needs the secret itself.
- `metadata_private` in `users` is sensitive domain data and should not be returned by public API contracts.
- `audit_logs.details` should avoid storing raw secrets or credentials.

## 7. Next Additions (Planned)

- Phone verification tokens
- WebAuthn credential registries
- Billing, quotas, and usage tracking tables

Each addition must define ownership, constraints, and indexes in this document when migrations are introduced.

## 8. Status

The database baseline now documents current tables, intended ownership, key constraints, and lifecycle expectations for task `00-01`, including session expiry/revocation persistence alignment.
