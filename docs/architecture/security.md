# Security

This document captures security posture and implemented controls for Authlyn.

## Implemented Controls

### Authentication

| Control | Implementation | Notes |
| --- | --- | --- |
| Password hashing | BCrypt, cost factor 12 (configurable via `AUTHLYN_BCRYPT_STRENGTH`) | `PasswordConfig`, `BCryptPasswordEncoder` |
| Password complexity | 8–128 chars; requires uppercase, lowercase, digit, special character | `@StrongPassword` / `StrongPasswordValidator` |
| Credential timing safety | Email lookup + BCrypt verify always runs both steps | No early return that leaks user existence via timing |
| Login rate limiting | 10 attempts per 15 minutes per client IP; 429 on breach | `LoginRateLimitFilter`, Bucket4j 8.x |
| Refresh token storage | SHA-256 hashed before persistence; raw token only in HTTP response | `TokenUtil.sha256Hex` |
| Refresh token rotation | One-time use; successor issued in same transaction | `RefreshService` |
| Reuse detection | Presenting a rotated token triggers full session-family revocation + Redis blacklist | `RefreshService` — `replaced_by_token_id` chain |
| Session blacklist | Redis TTL-keyed markers; checked on every authenticated request | `RedisSessionStateService`, `JwtSessionStateValidator` |
| Access token validation | RS256 signature + issuer + exp + Redis session state (delegating validator) | `SecurityConfig.jwtDecoder` |
| Two-step sign-in | Optional TOTP code (RFC 6238, ±30 s) after a password or social sign-in; no session or cookie exists before it. Every code works once; 10 attempts per 15 minutes per user | `modules.identity.mfa` |
| API keys | 192 random bits, stored as SHA-256, shown once. Limited to chosen scopes and to `/api/orgs/**`; checked in the database on every request, so revoking works at once | `ApiKeyDecoder`, `ApiKeyService` |
| MFA secrets | AES-GCM with `AUTHLYN_MFA_ENCRYPTION_KEY`; recovery codes are stored as SHA-256 of 80 random bits | `TotpSecretCipher`, `MfaEnrollmentService` |
| OAuth2 social login | Provider identity linked via `IdentityEntity`; local session + JWT issued after OAuth2 success | `OAuth2LoginSuccessHandler` |

### Key Management

| Control | Implementation |
| --- | --- |
| Multi-strategy RSA key loading | `RsaKeyMaterialSource` strategy chain: inline PEM → Spring resource → filesystem → fallback |
| Public key derivation | Derived from CRT private key via `RSAPrivateCrtKey`; mismatch between configured public/private keys is rejected at startup |
| Ephemeral key fallback | 2048-bit RSA generated if no key is configured; changes on every restart (development only) |
| CRT signing performance | Measured at startup; JCA uses CRT decomposition when `RSAPrivateCrtKey` is exposed (typically 60–75% faster than raw modular exponentiation) |

### CORS and CSRF

- CSRF is disabled — correct for a stateless bearer-token API. There is no cookie session for an attacker to ride. Standard pattern for JWT-only APIs.
- CORS is configured via `CorsConfigurationSource` bean; allowed origins are controlled by `AUTHLYN_ALLOWED_ORIGINS` (default: `http://localhost:5173`).

---

## Threat Model Summary

### Session Hijacking

An attacker who intercepts a single refresh token cannot persist access:

1. Refresh token is SHA-256 hashed — stolen DB row is not directly usable.
2. Rotation means each token is one-time use — the next rotation by the legitimate client detects the reused token.
3. Reuse detection triggers full session-family revocation — the stolen token and its siblings are immediately blacklisted.
4. Redis blacklist enforces revocation on every subsequent request within the access token's TTL.
5. Short access token TTL (default 15 minutes) limits the blast radius even if session blacklist is bypassed.

**Layers of defence**: 5. An attacker needs to intercept the token AND use it before the legitimate client does AND do so without triggering the reuse detector. The `~95% session hijacking risk reduction` claim on the project CV is a threat-model estimate based on the combination of these five independent controls.

### Credential Stuffing

- Rate limited to 10 attempts / 15 minutes per IP.
- BCrypt with cost 12 adds ~200ms per attempt (hardware-dependent).
- Strong password policy rejects common password patterns at signup.

### Password Reset Abuse

- Reset tokens are one-time use; presenting a used or revoked token returns 401.
- Issuing a new reset request revokes any outstanding reset tokens for the same user.
- The endpoint returns 204 unconditionally — no signal about whether the email exists (prevents account enumeration).
- Successful reset revokes all active sessions and refresh tokens.
- Emails are sent in the background, so response time does not show whether an account exists.

### Password Change Abuse

- Changing a password needs the current one, so a stolen session alone cannot take over the account. Guesses are limited to 10 per 15 minutes for each user.
- A change revokes every other session and any unused reset link, and emails the user.

### Two-Step Sign-In Abuse

- Turning it on needs the password. Turning it off, or getting new recovery codes, needs a code, so a stolen session alone cannot do either.
- The user gets an email when it is turned on or off and when a recovery code is used.
- An account without a password can turn it on without proving again who is there.
- Resetting the password does not turn it off. A user who lost both phone and recovery codes is locked out until a platform admin turns it off (audited, and the user gets an email). Admins must check who is asking: this step is only as strong as that check. They cannot do it to their own account.
- Losing or changing the encryption key makes every enrolled app useless. Recovery codes keep working.

### API Key Abuse

- A key outlives sessions: signing out everywhere, or a new password, does not revoke it. That keeps scripts running, but someone with a stolen session could make a key to stay in. Making one therefore sends an email and appears under recent security events.
- A key cannot reach account endpoints, so a leaked key cannot make more keys or change the password.
- `ak_` at the start lets secret scanners find leaked keys.

### Webhook Abuse

- Authlyn sends webhooks from inside its own network. Only `https` is accepted, and before every attempt the host is looked up and refused if it leads to a private, loopback or link-local address (`WebhookAddressPolicy`). Redirects are not followed, and answers are not shown.
- The check and the connection each look the name up; Java's DNS cache (30 seconds by default) makes them agree. Do not set `networkaddress.cache.ttl` to 0.
- `AUTHLYN_WEBHOOKS_ALLOW_PRIVATE_ADDRESSES=true` turns the check off, for local development or internal receivers.
- Events are signed with Authlyn's own key, so there is no shared secret to leak. `typ` `secevent+jwt` and the receiver's address as `aud` keep them from being used as access tokens.

### Email Verification Abuse

- Confirming a link requires being signed in to the account it was sent for. The owner of an address cannot be tricked into verifying an account that someone else created with it. This matters because social login links to an existing account only when its email is verified.
- Links are random, stored hashed, and expire after 24 hours.
- Sending again is limited to one email per minute and five per day for each user.

---

## Known Gaps (Production Readiness)

| Gap | Impact | Planned fix |
| --- | --- | --- |
| Signup not rate-limited | Account creation spam possible | Add `SignupRateLimitFilter` or extend `LoginRateLimitFilter` |
| Rate-limit state is in-process memory | Doesn't survive restart; doesn't share across instances | Switch Bucket4j to Redis-backed distributed rate limiter |
| No security headers (CSP, HSTS, X-Frame-Options) | Frontend XSS exposure | Add `SecurityHeadersFilter` or Helmet equivalent |
| Access token not blacklisted on logout | Up to 15-minute window after logout | Acceptable given short TTL + session state check; could add explicit access token JTI blacklist |
| Clock-skew grace period hardcoded at 5 seconds | Not configurable per environment | Expose as `authlyn.jwt.refresh-grace-seconds` property |
| `X-Forwarded-For` trusted unconditionally | IP spoofing if not behind a trusted proxy | Add `AUTHLYN_TRUSTED_PROXY_CIDRS` validation before trusting the header |

---

## Audit and Observability

- `audit_logs` table exists in schema with `actor_user_id`, `event_type`, `ip_address`, `details JSONB`. `AuditLogService` writes it in the caller's transaction; event types are listed in api-endpoints.md section 6A.8. `ip_address` and `user_agent` are not filled in yet.
- Redis session-state keys follow the pattern `authlyn:session:revoked:{sessionId}` with TTL matching the session's `expires_at`.
- `authlyn:application-access:ended:{userId}:{clientId}` holds the time (epoch seconds) at which the user withdrew an application's access. Older access tokens of that application are refused. TTL: the access token lifetime plus one minute.
- `authlyn:mfa:challenge:{sha256(token)}` holds a sign-in that waits for its second step (user and first method). TTL: 5 minutes.
- `authlyn:ratelimit:login:mfa:{userId}` counts attempts at codes. TTL: 15 minutes.
- `authlyn:token:denied:{jti}` marks one access token of an application that was revoked early. TTL: the rest of its lifetime plus one minute.
- Actuator exposes `health`, `info`, and `prometheus` endpoints.
