# API Endpoints

This document defines externally visible HTTP contracts for Authlyn.

It is the API-side counterpart of `docs/architecture/interfaces.md` and should be updated when request/response signatures, auth requirements, or endpoint semantics change.

## 0. Conventions

### 0.1 Base and Versioning

- Application API base path: `/api`
- Public unauthenticated application endpoints start with `/api/public/*`
- Protected user application endpoints use `/api/*`
- Explicit exceptions may exist outside `/api` for standards-based or operational endpoints documented here, such as `/.well-known/*` and `/actuator/*`.
- First contract generation is treated as `v1` behavior, even if path versioning is not yet enabled.

### 0.2 Authentication Modes

- `public`: no bearer token required
- `bearer-user`: valid user access token required
- `bearer-admin`: valid access token with the `SCOPE_admin` authority (issued to platform admins; see section 6.2)
- `api-key`: an API key in place of the access token, `Authorization: Bearer ak_…` (section 2.12). Works on `/api/orgs/**` only
- `client`: the caller authenticates as a registered OAuth client (Phase 2, section 7)

### 0.3 Error Envelope (Logical Contract)

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Human readable message",
    "requestId": "trace-or-correlation-id",
    "details": {}
  }
}
```

### 0.4 Standard Status Behavior

- `200 OK`: successful query or action with response body
- `201 Created`: successful create action
- `204 No Content`: successful action with no body
- `400 Bad Request`: validation failure
- `401 Unauthorized`: missing/invalid auth
- `403 Forbidden`: insufficient scope/permission
- `404 Not Found`: target does not exist
- `409 Conflict`: duplicate or incompatible state
- `429 Too Many Requests`: rate limit exceeded

---

## 1. Public System Endpoints

### 1.1 JWKS

- **Method/Path:** `GET /.well-known/jwks.json`
- **Auth:** `public`
- **Purpose:** publish active public keys for JWT verification
- **Response:** JWKS JSON document
- **Mapped contract:** `JwksController`

### 1.2 Health and Operational Endpoints

- `GET /actuator/health` (`public`)
- `GET /actuator/info` (`public`)
- `GET /actuator/prometheus` (`public` or protected by env policy)

---

## 2. Identity Endpoints

### 2.1 Signup

- **Method/Path:** `POST /api/public/auth/signup`
- **Auth:** `public`
- **Mapped service:** `SignupService.signup`

#### Signup request

```json
{
  "email": "user@example.com",
  "password": "StrongPassword123!",
  "displayName": "Optional Name"
}
```

Password rules: 8–128 characters, must contain uppercase, lowercase, digit, and special character (`@StrongPassword`).

#### Signup success response (`201 Created`)

```json
{
  "userId": "uuid",
  "sessionId": "uuid",
  "accessToken": "jwt",
  "refreshToken": "opaque-token",
  "createdAt": "2026-04-21T00:00:00Z"
}
```

#### Signup expected errors

- `400` validation (including weak password)
- `409` email already exists

The account starts with `emailVerified: false`, and a verification link is emailed (section 2.9).

### 2.2 Login

- **Method/Path:** `POST /api/public/auth/login`
- **Auth:** `public`
- **Rate limit:** 10 attempts / 15 minutes / client IP; `429` on breach
- **Mapped service:** `LoginService.login`

#### Login request

```json
{
  "email": "user@example.com",
  "password": "StrongPassword123!"
}
```

#### Login success response (`200 OK`)

```json
{
  "userId": "uuid",
  "sessionId": "uuid",
  "accessToken": "jwt",
  "refreshToken": "opaque-token",
  "expiresAt": "2026-05-23T01:00:00Z"
}
```

#### Two-step sign-in answer (`202 Accepted`)

When the user turned on two-step sign-in, no session starts yet:

```json
{ "mfaToken": "opaque-token", "expiresAt": "2026-12-26T04:05:00Z" }
```

#### Login expected errors

- `400` malformed payload
- `401` invalid credentials
- `429` rate limit exceeded

### 2.2A Second Step

- **Method/Path:** `POST /api/public/auth/mfa/challenge`
- **Auth:** `public` (the `mfaToken` of a `202` answer, good for 5 minutes and one sign-in)
- **Mapped service:** `LoginService.completeMfa`

```json
{ "mfaToken": "opaque-token", "code": "123456" }
```

- `code` is six digits from the authenticator app or one of the recovery codes. Each works once.
- `200 OK`: same body as login.
- `401` the token is unknown, expired or used: start again with the first step
- `403` the code is wrong or was used before; the token stays valid
- `429` more than 10 attempts in 15 minutes for this user
- `503` the server has no encryption key, so it cannot check app codes; recovery codes still work

### 2.3 Refresh Token Rotation

- **Method/Path:** `POST /api/public/auth/refresh`
- **Auth:** `public` (refresh token in body)
- **Mapped service:** `RefreshService.rotate`
- A 5-second grace window is applied to the token's `expires_at` to absorb clock-skew retries.
- Presenting a previously rotated token triggers full session-family revocation (reuse detection).

#### Refresh request

```json
{
  "refreshToken": "opaque-token"
}
```

#### Refresh success response (`200 OK`)

```json
{
  "accessToken": "jwt",
  "refreshToken": "new-opaque-token",
  "accessTokenExpiresAt": "2026-05-23T01:00:00Z"
}
```

#### Refresh expected errors

- `401` invalid / revoked / expired / reused refresh token

### 2.4 Current User (`me`)

- **Method/Path:** `GET /api/me`
- **Auth:** `bearer-user`
- **Mapped service:** `CurrentUserService.getCurrentUser`

#### Me success response (`200 OK`)

```json
{
  "userId": "uuid",
  "email": "user@example.com",
  "emailVerified": false,
  "displayName": "Optional Name",
  "createdAt": "2026-04-21T00:00:00Z",
  "hasPassword": true,
  "identities": [{ "provider": "google", "email": "user@example.com" }]
}
```

`identities` are the social accounts that sign in to this user. Their `email` is `null` when the provider did not share one.

#### Me expected errors

- `401` missing/invalid/revoked bearer token

#### Update profile

- **Method/Path:** `PATCH /api/me/profile`
- **Auth:** `bearer-user`
- **Mapped service:** `CurrentUserService.updateProfile`

```json
{ "displayName": "New Name" }
```

- `200 OK` with the same body as `GET /api/me`. Spaces around the name are removed, and a blank name clears it.
- `400` `displayName` is missing or longer than 120 characters
- Only the display name can be edited so far. The other fields in UC-20 are not stored yet.

### 2.5 Logout (Current Session)

- **Method/Path:** `POST /api/auth/logout`
- **Auth:** `bearer-user`
- **Mapped service:** `LogoutService.logout`
- If the request body omits `sessionId`, the server uses the current access token's `sid` claim.

#### Logout request

```json
{
  "sessionId": "uuid"
}
```

#### Logout success response

- `204 No Content`

### 2.6 Logout All Sessions

- **Method/Path:** `POST /api/auth/logout-all`
- **Auth:** `bearer-user`
- **Mapped service:** `LogoutService.logoutAll`

#### Logout-all success response

- `204 No Content`

### 2.6A Your Sessions

- **Auth:** `bearer-user`
- **Mapped service:** `AccountSessionService`

| Method/Path | Result |
| --- | --- |
| `GET /api/auth/sessions` | `200 OK`: your active sessions, the current one first, then the most recently used |
| `DELETE /api/auth/sessions/{sessionId}` | `204 No Content`, also when it was already revoked; `404` when it is not yours |
| `POST /api/auth/logout-others` | `204 No Content`: every session except the current one is revoked |

```json
[{
  "id": "uuid", "userAgent": "Mozilla/5.0 …",
  "createdAt": "2026-12-25T04:00:00Z", "lastSeenAt": "2026-12-26T04:00:00Z", "expiresAt": "2027-01-24T04:00:00Z",
  "current": true
}]
```

- `userAgent` is `null` when the browser did not send one. `lastSeenAt` moves when the session refreshes its tokens, not on every request.
- IP address and location are not recorded, so the rows of UC-17 leave them out.

### 2.6B Change Password

- **Method/Path:** `POST /api/auth/password`
- **Auth:** `bearer-user`
- **Mapped service:** `PasswordChangeService.change`

```json
{ "currentPassword": "OldStrongPassword123!", "newPassword": "NewStrongPassword456!" }
```

- `204 No Content`. The current session stays signed in and all others are revoked. Unused password reset links stop working, and the user gets an email about the change.
- `400` the new password breaks the `@StrongPassword` rules or equals the current one
- `403` the current password is wrong (not `401`, which clients answer by refreshing their token)
- `409` the account has no password, because it only signs in with Google or GitHub
- `429` more than 10 attempts in 15 minutes for this user

### 2.6C Recent Security Events

- **Method/Path:** `GET /api/auth/security-events`
- **Auth:** `bearer-user`
- **Mapped service:** `SecurityEventService.newest`

```json
[{ "id": "uuid", "eventType": "session.started", "userAgent": "Mozilla/5.0 …", "createdAt": "2026-12-26T04:00:00Z" }]
```

- `200 OK` with the 20 newest events about the caller's account, newest first.
- `session.started` is a sign-in and the only type with a `userAgent`, which can be `null`. The other types are the `session.*`, `user.*`, `mfa.*` and `api_key.*` events of section 6A.8. Who caused an event is left out.

### 2.7 Password Reset Request

- **Method/Path:** `POST /api/public/auth/password-reset/request`
- **Auth:** `public`
- **Mapped service:** `PasswordResetService.requestReset`

#### Password-reset-request body

```json
{
  "email": "user@example.com"
}
```

#### Password-reset-request success

- `204 No Content` (constant shape — no account enumeration)
- The email must link to the frontend at `/auth/reset-password?token=<resetToken>`. The page removes the token from the address bar as soon as it loads. Emails are sent only when `AUTHLYN_MAIL_ENABLED=true`.

### 2.8 Password Reset Confirm

- **Method/Path:** `POST /api/public/auth/password-reset/confirm`
- **Auth:** `public`
- **Mapped service:** `PasswordResetService.confirmReset`

#### Password-reset-confirm request

```json
{
  "resetToken": "opaque-token",
  "newPassword": "NewStrongPassword456!"
}
```

`newPassword` must satisfy the same `@StrongPassword` rules as signup.

#### Password-reset-confirm success

- `204 No Content`
- Successful reset invalidates all active sessions and refresh tokens for the user.

#### Password-reset-confirm expected errors

- `400` invalid payload or weak password
- `401` invalid / expired / already-used token

### 2.9 Verify Email

- **Method/Path:** `POST /api/auth/verify-email`
- **Auth:** `bearer-user`
- **Mapped service:** `EmailVerificationService.verify`
- The email links to the frontend at `/auth/verify-email?token=<token>`. Links work for 24 hours, and an older link still works after a new one is sent.
- The caller must be signed in to the account the link was sent for. Without that, someone could sign up with another person's address, wait for that person to click the link, and keep a verified account protected by their own password.

#### Verify-email request

```json
{ "token": "opaque-token" }
```

#### Verify-email success

- `204 No Content`, also when the email is already verified

#### Verify-email expected errors

- `400` invalid or expired token, or a token sent to another account
- `401` missing/invalid/revoked bearer token

### 2.10 Send the Verification Email Again

- **Method/Path:** `POST /api/auth/verify-email/resend`
- **Auth:** `bearer-user`
- **Mapped service:** `EmailVerificationService.resend`
- **Rate limit:** one email per minute and five per 24 hours for each user, counting the one from signup
- `204 No Content`; nothing is sent if the email is already verified
- `400` the account has no email address (some GitHub accounts)
- `429` rate limit exceeded

### 2.11 Two-Step Sign-In Settings

- **Auth:** `bearer-user`
- **Mapped service:** `MfaEnrollmentService`

| Method/Path | Body | Result |
| --- | --- | --- |
| `GET /api/auth/mfa` | | `200 OK` with the status below |
| `POST /api/auth/mfa/totp/enroll` | `{ "password" }` | `200 OK`: `{ "secret", "otpauthUri" }`. Not on yet; asking again replaces the secret |
| `POST /api/auth/mfa/totp/confirm` | `{ "code" }` | `200 OK`: `{ "recoveryCodes": [8 codes] }`, shown only this once. Now it is on |
| `POST /api/auth/mfa/totp/disable` | `{ "code" }` | `204 No Content`: deletes the secret and the recovery codes |
| `POST /api/auth/mfa/recovery-codes` | `{ "code" }` | `200 OK`: 8 new recovery codes; the old ones stop working |

```json
{ "available": true, "enabled": true, "enabledAt": "2026-12-26T04:00:00Z", "recoveryCodesLeft": 8 }
```

- `available` is `false` when `AUTHLYN_MFA_ENCRYPTION_KEY` is not set. Turning it on then answers `503`.
- `password` is needed only when the account has one.
- `code` is an app code, and for the last two rows a recovery code works too.
- `403` wrong password or code; `409` already on, or nothing to confirm or turn off; `429` more than 10 attempts in 15 minutes.
- Turning it on or off, and using a recovery code, sends an email. Other sessions stay signed in.

### 2.12 API Keys

- **Auth:** `bearer-user`, from Authlyn's own frontend only. A key cannot list, make or revoke keys.
- **Mapped service:** `ApiKeyService`

| Method/Path | Result |
| --- | --- |
| `GET /api/me/api-keys` | `200 OK`: your keys, newest first. Expired ones stay listed; revoked ones do not |
| `POST /api/me/api-keys` | `201 Created`: `{ "apiKey": { … }, "key": "ak_…" }`. `key` is never shown again |
| `DELETE /api/me/api-keys/{keyId}` | `204 No Content`: the key stops working at once. `404` when it is not yours or was revoked before |

```json
{ "name": "Backup script", "scopes": ["orgs:read"], "expiresInDays": 90 }
```

```json
{
  "id": "uuid", "name": "Backup script", "prefix": "ak_1a2b3c4d", "scopes": ["orgs:read"],
  "createdAt": "2026-12-26T04:00:00Z", "lastUsedAt": null, "expiresAt": "2027-03-26T04:00:00Z"
}
```

- `scopes`: one or both of `orgs:read` and `orgs:write`. `expiresInDays`: 1-365, or `null` for a key that never expires.
- `lastUsedAt` is exact to about a minute.
- `400` invalid name, scopes or expiry; `409` the user already has 20 keys.
- A request with a key acts as its owner, so organization membership and roles are checked as usual. An unknown, expired or revoked key, or one whose owner was deleted, gives `401`; a missing scope or any path outside `/api/orgs/**` gives `403`.
- Making a key sends an email. Signing out everywhere or changing the password does not revoke keys.

---

## 3. OAuth2 Social Login

OAuth2 login is active only when at least one provider (`google` or `github`) is configured via environment variables.

### 3.1 Initiate OAuth2 Login

- **Method/Path:** `GET /oauth2/authorization/{provider}`
- **Auth:** `public`
- **Values for `{provider}`:** `google`, `github`
- **Behavior:** Spring Security redirects to the provider's authorization endpoint.

### 3.2 OAuth2 Callback (Internal)

- **Method/Path:** `GET /login/oauth2/code/{provider}`
- **Auth:** `public` (handled internally by Spring Security)
- **Mapped handler:** `OAuth2LoginSuccessHandler.onAuthenticationSuccess`
- On success: resolves the local user, creates a session, stores a one-time login code in Redis (60 s, SHA-256 keyed), then redirects to:

```text
${authlyn.web.oauth2-redirect-uri}?code=<one-time-code>
```

- A user with two-step sign-in gets no session yet. The redirect also carries `flow=oauth&request=...` when the sign-in was on the way to another application, and the exchange below answers `202`.
- Tokens are never placed in the URL. The frontend exchanges the code with `POST /api/public/auth/oauth/exchange`.
- Account resolution: a known `(provider, providerUserId)` signs in as its linked user. Otherwise the provider email is used only when the provider sends `email_verified=true`, and links to an existing account only if that account's email is verified too. Any other email match is refused with `?error=account_link_required`. GitHub sends no `email_verified`, so its email is treated as unverified.
- Other error redirects: `?error=account_disabled` (linked user deleted).

Default redirect URI: `http://localhost:5173/oauth/callback`

### 3.3 Exchange One-Time Login Code

- **Method/Path:** `POST /api/public/auth/oauth/exchange`
- **Auth:** `public` (one-time code in body)
- **Mapped service:** `OAuthLoginCodeService.exchange`
- Request: `{ "code": "..." }`. Response (`200 OK`): same shape as the login response (`userId`, `sessionId`, `accessToken`, `refreshToken`, `expiresAt`), or the `202` answer of section 2.2 when a second step is needed.
- Errors: `401` unknown, expired or already used code, or the session was revoked.

---

## 4. Organization Endpoints

All org endpoints require `bearer-user` authentication.

### 4.1 Create Organization

- **Method/Path:** `POST /api/orgs`
- **Auth:** `bearer-user`
- **Mapped service:** `OrgService.createOrg`

#### Create org request

```json
{
  "slug": "my-org",
  "name": "My Organization"
}
```

Slug must match `[a-z0-9-]{2,80}`.

#### Create org response (`201 Created`)

```json
{
  "id": "uuid",
  "slug": "my-org",
  "name": "My Organization",
  "createdAt": "2026-05-23T00:00:00Z"
}
```

The creating user is automatically added as an `admin` member.

### 4.2 List User's Organizations

- **Method/Path:** `GET /api/orgs`
- **Auth:** `bearer-user`
- **Response:** `200 OK` — array of `OrgResponse`

### 4.3 Get Organization

- **Method/Path:** `GET /api/orgs/{orgId}`
- **Auth:** `bearer-user`
- **Response:** `200 OK` — `OrgResponse`
- **Errors:** `404` if not found or deleted

### 4.4 Add Member

- **Method/Path:** `POST /api/orgs/{orgId}/members`
- **Auth:** `bearer-user` (requesting user must be admin member)

#### Add member request

```json
{
  "userId": "uuid"
}
```

#### Add member response (`201 Created`)

```json
{
  "id": "uuid",
  "orgId": "uuid",
  "userId": "uuid",
  "status": "active",
  "createdAt": "2026-05-23T00:00:00Z"
}
```

#### Errors

- `403` requesting user is not an admin member
- `409` user is already a member

### 4.5 List Members

- **Method/Path:** `GET /api/orgs/{orgId}/members`
- **Auth:** `bearer-user`
- **Response:** `200 OK` — array of `OrgMemberResponse`

---

## 5. Role Endpoints

### 5.1 Create Role

- **Method/Path:** `POST /api/orgs/{orgId}/roles`
- **Auth:** `bearer-user` (admin member)

#### Create role request

```json
{
  "key": "billing-admin",
  "name": "Billing Administrator",
  "description": "Optional description"
}
```

#### Create role response (`201 Created`)

```json
{
  "id": "uuid",
  "orgId": "uuid",
  "key": "billing-admin",
  "name": "Billing Administrator",
  "description": "Optional description",
  "systemRole": false,
  "createdAt": "2026-05-23T00:00:00Z"
}
```

### 5.2 List Roles

- **Method/Path:** `GET /api/orgs/{orgId}/roles`
- **Auth:** `bearer-user`
- **Response:** `200 OK` — array of `RoleResponse`

### 5.3 Assign Role to Member

- **Method/Path:** `POST /api/orgs/{orgId}/members/{memberId}/roles`
- **Auth:** `bearer-user` (admin member)

#### Assign role request

```json
{
  "roleId": "uuid"
}
```

- `204 No Content` on success (idempotent — re-assigning an existing role is a no-op)

### 5.4 Revoke Role from Member

- **Method/Path:** `DELETE /api/orgs/{orgId}/members/{memberId}/roles/{roleId}`
- **Auth:** `bearer-user` (admin member)
- **Response:** `204 No Content`

---

## 6. Admin Chatbot Endpoints

The admin assistant answers questions from the indexed architecture docs and can call a small set of admin tools. It needs `OPENAI_API_KEY` and a Postgres database with the `pgvector` extension (migration `V4__chatbot_schema.sql`).

### 6.1 Ask the Assistant (Streaming)

- **Method/Path:** `POST /api/admin/chatbot/ask`
- **Auth:** `bearer-admin`, enforced as `@PreAuthorize("hasAuthority('SCOPE_admin')")`
- **Produces:** `text/event-stream`
- **Mapped controller/service:** `ChatbotController.ask` → `ChatbotService.stream`

#### Ask request

```json
{
  "conversationId": "4f8b7c0e-0000-0000-0000-000000000000",
  "message": "How many users signed up in the last 7 days?"
}
```

- `conversationId` (UUID, required): chosen by the client. The first message with a new id creates the conversation row.
- `message` (string, required, not blank).

#### Ask success response (`200 OK`)

- A Server-Sent Events stream. Each event's `data` is the next chunk of the assistant's answer as plain text; the stream ends when the answer is complete.
- The last 10 messages of the conversation are kept as model context. Each answer is capped at 500 output tokens.
- If the model provider fails mid-stream, the stream ends with one fallback chunk saying the assistant is unavailable, instead of an error status.

#### Ask expected errors

- `400` missing `conversationId` or blank `message`
- `401` missing or invalid bearer token
- `403` token lacks the `SCOPE_admin` authority

#### Tools available to the assistant

| Tool | Effect |
| --- | --- |
| `countRecentSignups(days)` | Count sign-ups in the last 1-90 days |
| `countActiveSessions()` | Count sessions that are neither revoked nor expired |
| `recentSignupsByDay(days)` | Sign-ups per day for the last 1-30 days |
| `listUserSessions(userId)` | Active session ids and timestamps for one user; no credentials or PII |
| `proposeRevokeSession(sessionId)` | Returns a one-time 8-character confirmation code, valid 5 minutes |
| `confirmRevokeSession(sessionId, code)` | Revokes the session only if the code matches the proposal for that session |

Revocation is two-step on purpose: the assistant must show the code to the admin, and the admin must send it back before anything is revoked. Tools never take an `orgId`; they are platform-scoped.

### 6.2 Platform Admins and the `admin` Scope

- A platform admin is a user with `users.platform_role = 'admin'`. It is unrelated to being an `admin` member of an organization.
- Login, social-login exchange and refresh add `admin` to the `scope` of a platform admin's access token.
- Every path under `/api/admin/**` requires `SCOPE_admin`: `401` without a valid token, `403` without the scope.
- The role is read each time a token is issued. A newly promoted admin gets the scope at the next refresh or sign-in; a demoted admin keeps it until the current access token expires (15 minutes by default).
- The first admins come from `AUTHLYN_BOOTSTRAP_ADMIN_EMAILS` (comma-separated): at startup, listed users are promoted if their email is **verified**. Unverified accounts are skipped, because anyone can sign up with an address they do not own. Password sign-ups cannot verify their email yet, so for a local account set the role in SQL (see the local development runbook).

---

## 6A. Admin Console Endpoints

All are `bearer-admin`, mapped to `AdminConsoleController` (6A.1-6A.5, 6A.9) and `AdminDirectoryController` (6A.6-6A.8). Deleted users are left out of the user and session lists and counts; sign-in counts include them. An **active session** is neither revoked nor expired. A **sign-in** is a session being started, so signing up counts as one.

Paged endpoints take `page` (from 0, default 0) and `size` (1-100, default 20) and return:

```json
{ "items": [], "page": 0, "size": 20, "totalItems": 0, "totalPages": 0 }
```

Out-of-range parameters return `400`.

### 6A.1 Stats

- **Method/Path:** `GET /api/admin/stats?days=30`
- `days` (1-90, default 30) sets the length of `signInsByDay`, which has one entry per UTC day, oldest first, ending today, including days with zero sign-ins.

```json
{
  "users": 12,
  "newUsersLast7Days": 3,
  "organizations": 2,
  "activeSessions": 9,
  "signInsLast24Hours": 4,
  "signInsByDay": [{ "date": "2026-12-26", "count": 4 }],
  "recentSignIns": [
    { "sessionId": "uuid", "userId": "uuid", "email": "user@example.com", "displayName": null, "signedInAt": "2026-12-26T04:00:00Z" }
  ]
}
```

`recentSignIns` holds the 5 newest sessions, revoked ones included.

### 6A.2 List Users

- **Method/Path:** `GET /api/admin/users?q=&role=&page=&size=`
- `q` matches part of the email or display name (case-insensitive), or a whole user id. `role` is `admin` or `user`. Newest accounts first.

```json
{
  "id": "uuid", "email": "user@example.com", "emailVerified": false, "displayName": null,
  "platformRole": "user", "createdAt": "2026-12-01T00:00:00Z", "lastActiveAt": null,
  "organizations": [{ "id": "uuid", "name": "Acme", "slug": "acme", "membership": "admin" }]
}
```

`lastActiveAt` is the newest `last_seen_at` of the user's sessions; it moves at sign-in and at each token refresh.

### 6A.3 User Detail

- **Method/Path:** `GET /api/admin/users/{userId}`
- **Response:** the fields of 6A.2 plus `signInMethods` (`"password"` and provider names such as `"google"`), `twoStepSignIn` (whether it is on) and `sessions`, the user's active sessions in the shape of 6A.4.
- `404` when the user does not exist or is deleted.

#### Turn off two-step sign-in for a user

- **Method/Path:** `DELETE /api/admin/users/{userId}/mfa`, for a user who lost both the app and the recovery codes
- `204 No Content`, also when it was already off. Their sessions stay signed in, and they get an email.
- `404` when the user does not exist or is deleted; `409` for the admin's own account, which needs a code (section 2.11)

### 6A.4 List Active Sessions

- **Method/Path:** `GET /api/admin/sessions?page=&size=`, most recently seen first

```json
{
  "id": "uuid", "userId": "uuid", "email": "user@example.com", "displayName": null,
  "userAgent": "Mozilla/5.0 ...", "createdAt": "2026-12-26T04:00:00Z",
  "lastSeenAt": "2026-12-26T04:00:00Z", "expiresAt": "2027-01-25T04:00:00Z"
}
```

`userAgent` is what the browser sent at sign-in, cut to 512 characters; `null` for sessions started before it was recorded. IP address and location are not recorded.

### 6A.5 Revoke a Session

- **Method/Path:** `DELETE /api/admin/sessions/{sessionId}`
- Revokes the session and its refresh tokens; its access tokens stop working at once. Writes a `session.admin_revoked` row to `audit_logs`.
- `204`, also when the session was already revoked (no second audit row). `404` when it does not exist.

### 6A.6 List Organizations

- **Method/Path:** `GET /api/admin/organizations?page=&size=`, sorted by name

```json
{ "id": "uuid", "name": "Acme", "slug": "acme", "createdAt": "2026-12-01T00:00:00Z", "members": 11, "roles": 2 }
```

### 6A.7 List Organization Roles

- **Method/Path:** `GET /api/admin/roles?page=&size=`, sorted by organization name, then role name
- Read-only. Roles are created and assigned by each organization's admins (section 5). `assignments` counts the members who hold the role. Permissions are not returned because nothing writes `role_permissions` yet.

```json
{
  "id": "uuid", "key": "billing-admin", "name": "Billing Administrator", "description": null, "systemRole": false,
  "organization": { "id": "uuid", "name": "Acme" }, "assignments": 3, "createdAt": "2026-12-01T00:00:00Z"
}
```

### 6A.8 Audit Log

- **Method/Path:** `GET /api/admin/audit-log?event=&q=&page=&size=`, newest first
- `event` is an exact event type. `q` matches part of the email or display name of the actor or the target (case-insensitive).

```json
{
  "id": "uuid", "eventType": "role.assigned",
  "actor": { "id": "uuid", "email": "admin@example.com", "displayName": null },
  "target": { "id": "uuid", "email": "user@example.com", "displayName": null },
  "organization": { "id": "uuid", "name": "Acme" },
  "details": { "role": "billing-admin" },
  "createdAt": "2026-12-26T04:00:00Z"
}
```

`actor`, `target` and `organization` are `null` when they do not apply. Deleted users and organizations still appear here.

| Event type | Written when | `details` |
| --- | --- | --- |
| `session.admin_revoked` | an admin revokes a session | `sessionId` |
| `session.revoked` | a user signs out one of their other sessions; one event per session | `sessionId` |
| `session.refresh_reuse_detected` | a used refresh token is replayed, which revokes the session; once per token | `sessionId` |
| `oauth.refresh_reuse_detected` | an application's used refresh token is replayed, which ends that application's access | `clientId` |
| `oauth.grant_revoked` | a user takes back what they allowed an application to do | `clientId` |
| `user.created` | someone signs up | `method`: `password`, or the provider, such as `google` |
| `user.password_changed` | a signed-in user changes their password | |
| `user.password_reset` | a user sets a new password from a reset link | |
| `user.profile_updated` | a user changes their display name | |
| `user.email_verified` | a user opens the link sent to their email | |
| `user.platform_admin_granted` | startup promotes a bootstrap admin (no actor) | |
| `mfa.totp_enrolled`, `mfa.totp_removed` | a user turns two-step sign-in on or off | |
| `mfa.admin_removed` | an admin turns two-step sign-in off for a user | |
| `mfa.recovery_code_used` | a recovery code is used | `left` |
| `mfa.recovery_codes_replaced` | a user asks for new recovery codes | |
| `api_key.created`, `api_key.revoked` | a user makes or revokes an API key | `name`, `prefix` |
| `api_key.admin_revoked` | an admin revokes a user's API key | `name`, `prefix` |
| `organization.created` | | `slug` |
| `organization.member_added` | | |
| `role.created`, `role.assigned`, `role.revoked` | | `role` (its key) |
| `oauth_client.created`, `oauth_client.updated`, `oauth_client.enabled`, `oauth_client.disabled`, `oauth_client.secret_rotated`, `oauth_client.deleted` | an admin changes the client registry (section 7.12) | `clientId` |
| `webhook.created`, `webhook.updated`, `webhook.deleted` | an admin changes the webhooks | `host` |

Each row is written in the same transaction as the action, and so are its webhook deliveries (section 6A.11). Sign-ins are not audited here; see sessions. CSV export and date filters (UC-46) are not built yet.

### 6A.9 API Keys

- **List:** `GET /api/admin/api-keys?page=&size=`, everyone's keys, newest first. Expired keys are included; revoked keys and keys of deleted users are not.
- **Response:** the fields of a key in section 2.12 plus its owner's `userId`, `email` and `displayName`.
- **Revoke:** `DELETE /api/admin/api-keys/{keyId}`. The key stops working at once, and its owner sees this under recent security events. `204`, also when it was already revoked; `404` when it does not exist.
- An admin cannot make keys for someone else.

### 6A.10 Settings

- **Method/Path:** `GET /api/admin/settings` (`AdminSettingsController`)
- How the deployment is configured. Settings come from environment variables, so there is no endpoint to change them. Secrets are never included, only whether they are set.

```json
{
  "issuer": "https://auth.example.com", "frontendUrl": "https://example.com", "allowedOrigins": ["https://example.com"],
  "trustedProxies": ["10.0.0.0/8"], "signInProviders": ["github", "google"], "twoStepSignIn": true,
  "emailFrom": "Authlyn <no-reply@example.com>", "temporarySigningKey": false, "assistant": true,
  "accessTokenMinutes": 15, "refreshTokenDays": 30, "passwordResetTokenMinutes": 60, "emailVerificationTokenHours": 24
}
```

`emailFrom` is `null` when no email is sent. `temporarySigningKey` means no key is configured (local development): tokens stop working after a restart. `assistant` says whether section 6 has an API key.

### 6A.11 Webhooks

Tells other systems about events. Mapped to `WebhookController`.

| Method/Path | Result |
| --- | --- |
| `GET /api/admin/webhooks` | `200`: all webhooks, oldest first |
| `POST /api/admin/webhooks` | `201`: the new webhook. `409` when there are 20 already |
| `PUT /api/admin/webhooks/{webhookId}` | `200`: the changed webhook. The body replaces all three fields |
| `DELETE /api/admin/webhooks/{webhookId}` | `204`: deletes its deliveries too |
| `POST /api/admin/webhooks/{webhookId}/test` | `202`: queues a `webhook.test` event. `409` when it is paused |
| `GET /api/admin/webhooks/{webhookId}/deliveries?page=&size=` | `200`: newest first, of the last 30 days |
| `POST /api/admin/webhooks/{webhookId}/deliveries/{deliveryId}/resend` | `202`: starts over with the same `id`. `409` while it is still on its way |

```json
{ "url": "https://crm.example.com/hooks", "events": ["user.*", "session.*"], "enabled": true }
```

- **Webhook:** the fields above plus `id`, `createdAt` and `lastStatus` (of its newest delivery, or `null`).
- `events`: groups of the event types in section 6A.8: `user.*`, `session.*`, `mfa.*`, `api_key.*`, `organization.*`, `role.*`, `oauth.*`, `oauth_client.*`. New types in a group are included.
- `url`: `https`, without a user name or fragment. `400` otherwise. An address in a private network is accepted here but refused when sending, because a name can change where it points.
- `enabled: false` pauses it: nothing new is queued, and what was queued waits.

```json
{
  "id": "uuid", "eventType": "user.created", "status": "pending", "attempts": 1, "responseStatus": 503, "error": null,
  "payload": { "userId": "uuid", "actorId": "uuid", "organizationId": null, "details": { "method": "password" } },
  "createdAt": "2026-12-26T04:00:00Z", "nextAttemptAt": "2026-12-26T04:01:00Z", "deliveredAt": null
}
```

- `status`: `pending`, `delivered` or `failed`. `error` is `timeout`, `connection_failed`, `unknown_host`, `address_not_allowed` or `internal_error` when there was no answer. What the receiver answered is not kept, only its status.

#### What a receiver gets

A `POST` with `Content-Type: application/secevent+jwt`. The body is a Security Event Token ([RFC 8417](https://www.rfc-editor.org/rfc/rfc8417)), pushed as in [RFC 8935](https://www.rfc-editor.org/rfc/rfc8935): a JWT with `typ` `secevent+jwt`, signed with a key from `/.well-known/jwks.json`.

```json
{
  "iss": "https://auth.example.com", "aud": ["https://crm.example.com/hooks"], "iat": 1798257603, "toe": 1798257600,
  "jti": "the delivery's id",
  "events": { "urn:authlyn:event:user.created": { "userId": "uuid", "actorId": "uuid", "organizationId": null, "details": {} } }
}
```

- Check the signature, `typ`, `iss` and `aud`, then answer with any `2xx` within 10 seconds. Redirects are not followed.
- An event can arrive more than once, and events can arrive out of order. `jti` is the same each time; `toe` is when it happened.
- Anything but `2xx` is tried again after 1 minute, 5 minutes, 30 minutes, 2 hours and 12 hours, then the delivery has failed.
- People appear as ids only, never with their email or name. `details` is what section 6A.8 lists for the event type.

---

## 7. OAuth 2.1 / OpenID Connect Authorization Server (Phase 2)

> **Status:** **implemented**, except the `organization` parameter with its `org_id` claim, and 7.13. Discovery lists only what works. Design, scope decisions and the token model are in [oidc-authorization-server.md](./oidc-authorization-server.md). Endpoints use the Spring Authorization Server default paths.

**Conventions for this section**

- OAuth endpoints (`/oauth2/*`, `/userinfo`, `/connect/*`) follow the RFCs, not section 0: form-encoded requests where the RFC says so, and errors in the RFC 6749 shape `{ "error": "...", "error_description": "..." }`.
- Client authentication modes: `client_secret_basic` or `client_secret_post` (confidential clients) and `none` (public clients, which name themselves with `client_id`: with PKCE for a code, and without it to refresh or revoke).
- Auth modes add `client`: the caller authenticates as a registered OAuth client.

### 7.1 OpenID Provider Discovery

- **Method/Path:** `GET /.well-known/openid-configuration` (also served at `/.well-known/oauth-authorization-server`, RFC 8414)
- **Auth:** `public`
- **Response (`200 OK`)** includes at least the following (`end_session_endpoint` only at the first path):

```json
{
  "issuer": "http://localhost:8080",
  "authorization_endpoint": "http://localhost:8080/oauth2/authorize",
  "token_endpoint": "http://localhost:8080/oauth2/token",
  "jwks_uri": "http://localhost:8080/.well-known/jwks.json",
  "userinfo_endpoint": "http://localhost:8080/userinfo",
  "revocation_endpoint": "http://localhost:8080/oauth2/revoke",
  "introspection_endpoint": "http://localhost:8080/oauth2/introspect",
  "end_session_endpoint": "http://localhost:8080/connect/logout",
  "response_types_supported": ["code"],
  "grant_types_supported": ["authorization_code", "refresh_token", "client_credentials"],
  "code_challenge_methods_supported": ["S256"],
  "token_endpoint_auth_methods_supported": ["client_secret_basic", "client_secret_post", "none"],
  "revocation_endpoint_auth_methods_supported": ["client_secret_basic", "client_secret_post", "none"],
  "introspection_endpoint_auth_methods_supported": ["client_secret_basic", "client_secret_post"],
  "scopes_supported": ["openid", "profile", "email", "offline_access", "orgs:read", "orgs:write", "admin"],
  "subject_types_supported": ["public"],
  "id_token_signing_alg_values_supported": ["RS256"]
}
```

### 7.2 JWKS (changed)

- **Method/Path:** `GET /.well-known/jwks.json` (section 1.1; unchanged path)
- **Change:** may return **more than one** key during rotation. Verifiers must select by `kid`.

### 7.3 Authorization Endpoint

- **Method/Path:** `GET /oauth2/authorize`
- **Auth:** browser session cookie `AUTHLYN_AS` (see 7.10); without it the browser is sent to `/auth/sign-in?flow=oauth&request=<this request's query, encoded>`, and comes back to `/oauth2/authorize?<request>` after signing in
- **Query parameters:**

| Parameter | Required | Notes |
| --- | --- | --- |
| `response_type` | yes | must be `code` |
| `client_id` | yes | registered, enabled client |
| `redirect_uri` | yes | exact string match with a registered URI |
| `scope` | yes | space-separated; subset of the client's `allowedScopes` |
| `state` | yes | opaque, returned unchanged |
| `code_challenge` | yes | PKCE, required for every client |
| `code_challenge_method` | yes | must be `S256` |
| `nonce` | when `openid` | copied into the ID token |
| `organization` | no | org id; the user must be a member, then `org_id` is put in the token |
| `prompt` | no | `none`, `login`, `select_account` (both ask for a new sign-in) or `consent` |
| `max_age` | no | asks for a new sign-in when the last one is older than this many seconds |

- **Success:** `302` to `redirect_uri?code=<code>&state=<state>` (code valid 5 minutes, single use).
- **Consent needed:** `302` to the frontend `/oauth/consent?client_id=...&scope=...&state=...` (see 7.9). This `state` belongs to Authlyn, not to the client.
- **Errors redirected to the client:** `access_denied` (user declined), `invalid_scope`, `invalid_request` (missing PKCE, bad `organization`), `login_required` / `consent_required` (with `prompt=none`).
- **Errors shown on an Authlyn error page, never redirected:** unknown `client_id`, disabled client, `redirect_uri` missing or not registered. The browser goes to the frontend `/oauth/error?error=...`, which explains the code and shows no text from its URL.
- **Consent form submission:** `POST /oauth2/authorize` (form-encoded `client_id`, `state`, and one `scope` field per approved scope), sent by the consent page. No `scope` field means the user declined: the client gets `access_denied`, and what the user allowed earlier stays allowed.

### 7.4 Token Endpoint

- **Method/Path:** `POST /oauth2/token`
- **Content type:** `application/x-www-form-urlencoded`
- **Auth:** `client` (`client_secret_basic`, or `client_id` in the body for public clients)

| `grant_type` | Required fields | Notes |
| --- | --- | --- |
| `authorization_code` | `code`, `redirect_uri`, `code_verifier` | Code is consumed. A reused code fails and revokes every token issued from it. |
| `refresh_token` | `refresh_token`, optional narrower `scope` | Rotates the refresh token. A reused refresh token revokes the whole authorization. |
| `client_credentials` | none | Confidential clients only. No refresh or ID token, and no `scope`: every scope is about a user, so asking for one gives `invalid_scope`. |

- **Success (`200 OK`):**

```json
{
  "access_token": "eyJ...",
  "token_type": "Bearer",
  "expires_in": 900,
  "scope": "openid profile orgs:read",
  "refresh_token": "opaque, only when offline_access was granted",
  "id_token": "eyJ..., only when openid was granted"
}
```

- **Errors (`400` unless noted):** `invalid_request`, `invalid_grant` (unknown, expired, reused or wrong-client code or refresh token; PKCE mismatch; `redirect_uri` mismatch), `unauthorized_client` (grant not allowed for this client), `invalid_scope`, `401 invalid_client` (bad client credentials).

### 7.5 Token Revocation (RFC 7009)

- **Method/Path:** `POST /oauth2/revoke`
- **Auth:** `client`
- **Body (form):** `token`, optional `token_type_hint` (`access_token` | `refresh_token`)
- **Response:** `200 OK` with an empty body, also when the token was unknown or already revoked. Revoking a refresh token ends its authorization, including the newest access token. Revoking an access token ends only that one. Either way the access token's `jti` goes on the Redis deny list until it expires, so Authlyn's own API refuses it too.
- **Errors:** `401 invalid_client` (bad client credentials), `400 invalid_client` (the token belongs to another client).

### 7.6 Token Introspection (RFC 7662)

- **Method/Path:** `POST /oauth2/introspect`
- **Auth:** `client` (confidential clients only)
- **Body (form):** `token`, optional `token_type_hint`
- **Response (`200 OK`):** `{ "active": true, "sub": "...", "client_id": "...", "scope": "...", "aud": [...], "exp": 0, "iat": 0, "sid": "..." }`, or `{ "active": false }` for unknown, expired or revoked tokens and for tokens whose session ended or whose client was disabled. It knows the tokens from 7.4, not the tokens of Authlyn's own frontend, which are inactive here. Any confidential client can ask about any token it holds.

### 7.7 UserInfo

- **Method/Path:** `GET /userinfo` (also `POST`)
- **Auth:** bearer access token with `openid` scope
- **Response (`200 OK`):** `sub` always; `email`, `email_verified` with `email`; `name` with `profile` (Authlyn stores no picture, locale or time zone).
- **Errors:** `401 invalid_token`, `403 insufficient_scope`.

### 7.8 RP-Initiated Logout

- **Method/Path:** `GET /connect/logout` (also `POST`)
- **Auth:** `public`, identified by `id_token_hint`
- **Parameters:** `id_token_hint` (required), `post_logout_redirect_uri` (must be registered for the client), `state`
- **Behavior:** revokes the Authlyn session in the hint's `sid` (same effect as section 2.5), clears `AUTHLYN_AS` unless the browser is signed in with another session, then redirects to `post_logout_redirect_uri?state=...` or to the frontend `/oauth/signed-out`. Any ID token the client got works as the hint, also an expired one or one whose session has ended.
- **Errors:** `302` to the frontend `/oauth/error?error=invalid_logout_request`, never to the client: hint missing, not an ID token from Authlyn, or for a disabled client; `client_id` (optional) that differs from the hint; `post_logout_redirect_uri` not registered.

### 7.9 Consent Details (for the consent screen)

- **Method/Path:** `GET /api/public/oauth/consent-details?client_id=...&scope=...`
- **Auth:** `public` (needs the `AUTHLYN_AS` cookie to report previously granted scopes)
- **Response (`200 OK`):**

```json
{
  "client": { "clientId": "acme-web", "name": "Acme", "logoUri": "https://...", "homepageUri": "https://..." },
  "signedInAs": "maya@example.com",
  "requestedScopes": [{ "scope": "orgs:read", "description": "See your organizations, members and roles" }],
  "previouslyGrantedScopes": ["openid", "profile"]
}
```

- `signedInAs` is the account the answer is for, or `null` when the browser is not signed in.
- **Errors:** `404` unknown or disabled client.

### 7.10 Browser Session Sign-In (for OAuth flows)

- **Method/Path:** `POST /api/public/auth/browser-session`
- **Auth:** `public`, same rate limit as login (section 2.2)
- **Request:** `{ "email": "...", "password": "..." }`
- **Success:** `204 No Content` and `Set-Cookie: AUTHLYN_AS=...; HttpOnly; Secure; SameSite=Lax; Path=/`. Creates a normal session; no tokens are returned in the body.
- **Second step:** `202 { mfaToken, expiresAt }` and no cookie when the user turned on two-step sign-in. `POST /api/public/auth/browser-session/mfa` with `{ "mfaToken", "code" }` then answers `204` and sets the cookie; its errors are those of section 2.2A.
- **Errors:** same as login (`401` with no hint whether the email exists, `429`).
- **Sign out:** `DELETE /api/public/auth/browser-session` revokes that session and clears the cookie (`204`).

### 7.11 My Authorized Applications (UC-25)

- `GET /api/me/oauth/authorizations` — `bearer-user`. Lists the clients the user allowed on the consent page, by name: `[{ "clientId", "name", "logoUri", "homepageUri", "scopes": [{ "scope", "description" }], "grantedAt" }]`. Disabled clients are included; first-party clients never asked, so they are not.
- `DELETE /api/me/oauth/authorizations/{clientId}` — `bearer-user`. Withdraws consent, which ends the client's codes and refresh tokens for the user on every device. Authlyn's own API and `/userinfo` refuse its access tokens at once; an API that validates tokens offline accepts them until they expire (15 minutes at most). Audited as `oauth.grant_revoked`. `204`; `404` if there is no consent.

### 7.12 OAuth Client Registry (admin)

Status: **implemented** (`OAuthClientController`), ahead of the endpoints that will use the registered clients.

All require `bearer-admin` (`SCOPE_admin`). Changes are audited as `oauth_client.*` (section 6A.8).

| Method/Path | Purpose | Success |
| --- | --- | --- |
| `POST /api/admin/oauth/clients` | Register a client | `201` with the client and, for confidential clients, the secret **once** |
| `GET /api/admin/oauth/clients` | List clients | `200` |
| `GET /api/admin/oauth/clients/{clientId}` | Read one client (never the secret) | `200` |
| `PATCH /api/admin/oauth/clients/{clientId}` | Change name, logo, redirect URIs, scopes, `enabled` | `200` |
| `POST /api/admin/oauth/clients/{clientId}/secret` | Rotate the secret; the old one stops working at once | `200` with the new secret once |
| `DELETE /api/admin/oauth/clients/{clientId}` | Delete; revokes all its tokens and consents | `204` |

Create request:

```json
{
  "clientId": "acme-web",
  "name": "Acme",
  "type": "public",
  "redirectUris": ["https://acme.example/callback"],
  "postLogoutRedirectUris": ["https://acme.example/"],
  "grantTypes": ["authorization_code", "refresh_token"],
  "allowedScopes": ["openid", "profile", "email", "offline_access", "orgs:read"],
  "audiences": ["authlyn-api"],
  "firstParty": false,
  "logoUri": "https://acme.example/logo.png",
  "homepageUri": "https://acme.example"
}
```

`redirectUris`, `postLogoutRedirectUris`, `allowedScopes`, `audiences`, `firstParty`, `logoUri` and `homepageUri` are optional. Create returns:

```json
{ "client": { "clientId": "acme-web", "enabled": true, "createdAt": "2026-12-26T04:00:00Z" }, "clientSecret": null }
```

`client` has every field of the request plus `enabled` and `createdAt`; the list (sorted by name, not paged), read and update endpoints return the same object. `clientSecret` is `null` for public clients. Rotating returns `{ "clientSecret": "..." }`, or `409` for a public client.

`PATCH` leaves out what should stay as it is; an empty `logoUri` or `homepageUri` removes it. `clientId`, `type`, `grantTypes`, `audiences` and `firstParty` cannot be changed.

Validation (`400`), also applied to the result of a `PATCH`:
- `clientId` is 3-64 lower-case letters, digits, dots, dashes or underscores, and does not look like a UUID, because a service's tokens carry it as `sub`, where a user's carry the user id.
- `type` is `public` or `confidential`. Public clients cannot use `client_credentials`.
- Redirect URIs must be absolute, use `https` (or `http://localhost` / `http://127.0.0.1` for development), and contain no fragment, wildcard, comma or user name. The logo and homepage follow the same rules.
- `authorization_code` needs a redirect URI, `refresh_token` needs `authorization_code`, and the `offline_access` scope needs `refresh_token`.
- `allowedScopes` may include `admin` only when `firstParty` is true and `client_credentials` is not granted, because admin rights belong to a user.

`409` when `clientId` is taken or reserved: `authlyn-web` is Authlyn's own frontend, and `authlyn-api` is its API, which would accept that client's ID tokens.

### 7.13 Platform Role (admin)

- `PUT /api/admin/users/{userId}/platform-role` — `bearer-admin`. Body `{ "platformRole": "admin" | "user" }`. `204`. An admin cannot demote themself, so the platform always keeps at least one admin (`409`).

### 7.14 Changes to Existing Endpoints

The first four are **implemented**, except `amr` on first-party tokens.

- **Every access token** (sections 2.2, 2.3, 3.3 included) gains `aud`, `scope`, `client_id` and `amr`. First-party logins get `client_id = authlyn-web`, `aud = ["authlyn-api"]`, and the scopes the user is entitled to (`orgs:read orgs:write`, plus `admin` for platform admins, which is already in place: section 6.2).
- **Every protected `/api/*` endpoint** rejects tokens whose `aud` lacks `authlyn-api` (`401`). `/api/admin/**` requires `SCOPE_admin`. Org endpoints (sections 4, 5) require `SCOPE_orgs:read` for reads and `SCOPE_orgs:write` for writes (`403`).
- **Every other protected endpoint** (`/api/me/**`, `/api/auth/**`, and anything new) accepts only `client_id = authlyn-web` (`403`), so an application a user signs in to can never change their password, profile or sessions. An endpoint opens to other applications only when it gets a scope of its own.
- **Section 3.2:** social login started from an OAuth flow (`/oauth2/authorization/{provider}?request=<authorize query, encoded>`) sets `AUTHLYN_AS` and resumes `/oauth2/authorize` instead of redirecting to `/oauth/callback`.
- **Section 2.4 (`me`)** adds `platformRole` to the response.

---

## 8. Planned Endpoint Families

### 8.1 Platform

- Rotating an API key in one step
- Audit query and the remaining admin-only operations

### 8.2 Advanced IAM

- Passkey (WebAuthn) registration and authentication
- Session management UI (view + revoke individual sessions)
- Token exchange (RFC 8693) and pushed authorization requests (Phase 3)
- SAML metadata and assertion consumer

---

## 9. Traceability

- Endpoint signatures in section 2 map to identity service contracts in `docs/architecture/interfaces.md`.
- Section 7 maps to `docs/architecture/interfaces.md` §3.4 and to the design in `docs/architecture/oidc-authorization-server.md`.
- If one changes, both files must be updated in the same task or pull request.
- Architecture doc governance rules: `docs/dev/contract-governance.md`.
