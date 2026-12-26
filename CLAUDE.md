# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What This Project Is

Authlyn is a full-stack Identity and Access Management (IAM) platform. The backend is a Spring Boot 4 application (Java 25) and the frontend is a React 19 + Vite + TypeScript app. The project is being built in phases. Phase 01 (core auth: JWT/JWKS, signup, login, refresh, logout/session revocation, password reset, social login, Redis-backed rate limiting) and its security hardening are done; organizations/roles and an admin AI chatbot are also in. Phase 02 is under way: Authlyn is an OAuth 2.1/OIDC authorization server (Spring Authorization Server) that other applications can use for sign-in; see `docs/tasks/03-02-oauth-authorization-server.md` for what is left.

## Commands

### Backend (run from project root)
```bash
./gradlew bootRun                                         # Start backend on :8080
./gradlew test                                            # Run all tests
./gradlew test --tests RsaKeyServiceTest                  # Run one test class
./gradlew test --tests RsaKeyServiceTest.testMethodName   # Run one test method
./gradlew test --tests com.authlyn.modules.identity.service.SignupServiceTest --tests com.authlyn.modules.identity.service.LoginServiceTest --tests com.authlyn.modules.identity.service.RefreshServiceTest --tests com.authlyn.modules.identity.service.LogoutServiceTest
./gradlew test --tests com.authlyn.modules.identity.service.PasswordResetServiceTest
./gradlew test --tests com.authlyn.modules.identity.controller.AuthControllerIntegrationTest
./gradlew test jacocoTestReport                           # Generate coverage report
./gradlew clean
```

### Frontend (run from `frontend/`)
```bash
npm run dev        # Vite dev server on :5173
npm run build
npm run lint
npm run typecheck
```

### Frontend Tests (run from `frontend/`)
```bash
npm run test           # Vitest (jsdom, @testing-library/react, MSW fake backend in src/test/msw)
npm run coverage       # Test coverage report
npm run test:e2e       # Playwright browser tests on the production build (first run: npx playwright install chromium)
```

### Infrastructure
```bash
docker compose up -d    # Start Redis (required for session revocation) and Mailpit (local inbox, http://localhost:8025); PostgreSQL is Neon — external
docker compose down -v  # Stop and wipe volumes
```

## Local Development Setup

1. Copy `.env.example` → `.env` and fill in DB credentials (Neon PostgreSQL is the team baseline)
2. `docker compose up -d`
3. `./gradlew bootRun`
4. `cd frontend && npm install && npm run dev`

Key env vars: `AUTHLYN_DB_URL`, `AUTHLYN_DB_USERNAME`, `AUTHLYN_DB_PASSWORD`, `AUTHLYN_REDIS_HOST/PORT/PASSWORD`. See `.env.example` for the full list.

Redis is now part of the auth runtime: revoked sessions are mirrored into Redis, and protected JWTs are checked against that session-state cache. Emails go through `MailService`: `SmtpMailService` when `AUTHLYN_MAIL_ENABLED=true`, otherwise nothing is sent.

## Architecture

### Request Flow
Frontend (`:5173`) → Vite proxy → Backend (`:8080`) → PostgreSQL + Redis

The Vite dev server proxies `/api`, `/actuator`, and `/.well-known` to the backend. Spring Security validates JWT tokens using keys from `/.well-known/jwks.json` and checks Redis-backed session revocation via the access token `sid` claim.

### Backend Package Layout (`src/main/java/com/authlyn/`)
- `modules/<domain>/` — product features: `modules.identity` (auth flows), `modules.org` (organizations, members, roles), `modules.apikey` (API keys), `modules.webhook` (webhooks), `modules.chatbot` (admin AI assistant). Each module owns its controllers, services, and DTOs.
- `shared/<capability>/` — reusable infrastructure (e.g., `shared.config.SecurityConfig`, `shared.security.jwt.*`).

New features belong in `modules.<domain>`. Cross-cutting concerns (security, config) go in `shared`.

### Key Backend Wiring
- **`SecurityConfig`** — CORS, OAuth2 resource server, JWT encoder/decoder beans, public endpoint whitelist
- **`JwtSessionStateValidator`** — rejects access tokens whose session id has been revoked in Redis
- **`RedisSessionStateService`** — stores session revocation markers in Redis, and those for one application token or one application's access
- **`JwtTokenService`** — issues access tokens for Authlyn's own frontend (`aud` = `authlyn-api`, `client_id` = `authlyn-web`, `scope`, `sid`). `SecurityConfig` refuses tokens without that `aud`, and closes every endpoint to other applications unless it checks a scope, as `/api/orgs/**` and `/api/admin/**` do
- **`PasswordResetService`** — issues one-time password reset tokens, emails the link, and revokes active sessions on confirmation
- **`PasswordChangeService`** — changes a signed-in user's password, keeps the current session and revokes the others
- **`modules.identity.mfa`** — optional two-step sign-in with an authenticator app and recovery codes. Every first step (password, social, browser session) answers `202` with an `mfaToken` instead of a session when the user turned it on; `MfaChallengeService` and `SecondFactorService` check the second. Needs `AUTHLYN_MFA_ENCRYPTION_KEY`; without it nobody can turn it on
- **`modules.apikey`** — a user's API keys. `ApiKeyDecoder` sits in front of the resource server's `JwtDecoder` and turns `Bearer ak_…` into the claims of a token with `client_id` = `api-key`, so scope checks and controllers need no changes. Keys reach only endpoints that check a scope other applications may have
- **`modules.webhook`** — tells other systems about audited events. `AuditLogService` publishes each event; `WebhookService.queue` saves a delivery in the same transaction; `WebhookDeliveryWorker` sends it as a signed Security Event Token and retries. So everything put in an audit event's `details` can leave Authlyn, and a new group of event types must be added to `WebhookRequest` and `EVENT_GROUPS`
- **`EmailVerificationService`** — emails a link at signup; confirming it needs a signed-in session for the same account (see `docs/architecture/security.md`)
- **`SmtpMailService`** — renders `src/main/resources/mail/*.txt` and sends in the background after the transaction commits; a failed send is only logged
- **`RsaKeyService`** — loads RSA keys from inline PEM, file path, or classpath; fails startup if none is configured, unless `AUTHLYN_JWT_ALLOW_EPHEMERAL_KEY=true` (local dev/tests) allows a random per-process key
- **`JwksController`** — serves `/.well-known/jwks.json` from the public key derived by `RsaKeyService`
- **`SignupService` / `LoginService` / `RefreshService` / `LogoutService`** — implement the current auth flow, including refresh rotation, reuse detection, and logout/logout-all revocation
- **`OAuth2LoginSuccessHandler` / `OAuthLoginCodeService`** — social login (Google/GitHub). The backend redirects to the frontend's `/oauth/callback?code=…` with a 60-second one-time code, which the frontend exchanges at `POST /api/public/auth/oauth/exchange`; tokens never go in URLs
- **Platform admins** — `users.platform_role` (`PlatformRole`) puts the `admin` scope in access tokens, and `SecurityConfig` requires `SCOPE_admin` for `/api/admin/**`. `PlatformAdminBootstrap` promotes verified users listed in `AUTHLYN_BOOTSTRAP_ADMIN_EMAILS` at startup
- **`AdminConsoleService`** (`modules.admin`) — read models and actions for the admin console; admin actions are recorded through `modules.platform`'s `AuditLogService`
- **`OAuthClientService`** — registry of the applications that will sign users in through Authlyn (`/api/admin/oauth/clients`, admin Applications page). Its tables have no JPA entities, so its test runs migration `V8` on H2
- **`modules.identity.authserver`** — signs users in to those applications (Spring Authorization Server: `/oauth2/authorize`, `/oauth2/token`, `/oauth2/revoke`, `/oauth2/introspect`, `/userinfo`, `/connect/logout`, discovery) and gives services their own tokens (client credentials). `AuthorizationServerConfig` lists what is switched on. The browser is signed in by the `AUTHLYN_AS` cookie (`BrowserSessionService`), which is an ordinary `sessions` row, so ending that session ends every application's access. `AuthorizedApplicationService` lists and withdraws what a user allowed. Design and known limits: `docs/architecture/oidc-authorization-server.md`
- **`LoginRateLimitFilter`** — per-IP login limit kept in Redis; `X-Forwarded-For` is trusted only from `AUTHLYN_TRUSTED_PROXY_CIDRS`
- **`ChatbotService`** (Spring AI 2.0, OpenAI, pgvector) — admin assistant at `POST /api/admin/chatbot/ask` (SSE), gated by `SCOPE_admin`. Needs `OPENAI_API_KEY` and pgvector; H2 tests set `authlyn.chatbot.index-on-startup=false`, and chatbot tests are plain Mockito tests
- **`AuthlynJwtProperties`** — binds `application.yml` JWT config (issuer, TTLs, key paths)
- Flyway manages schema (it needs `spring-boot-starter-flyway`; `flyway-core` alone runs nothing on Spring Boot 4). H2 tests build the schema from the entities instead, so check migrations and JSON columns against Postgres; JPA is set to `ddl-auto: validate` (never auto-generates tables). Migrations in `src/main/resources/db/migration/` (`V{n}__description.sql`)
- Actuator exposes only `health`, `info`, and `prometheus` (readiness/liveness probes enabled for container orchestration)

### Frontend Feature Layout (`frontend/src/`)
- `app/` — router setup (`createBrowserRouter`), app shell
- `features/<name>/` — self-contained feature slices: each has its own `api/`, `components/`, and screen files. Current features: `auth`, `account`, `admin`, `marketing`, `errors`, `onboarding`, `mobile`, `overview`.
- `components/ui/` — shared UI primitives (Button, InputField, Modal, etc.) styled with Tailwind
- `components/layout/` — layout shells (AuthShell, AccountShell, AdminShell, Sidebar)
- `components/auth/` — `RequireAuth` and `RequireAdmin` route-guard wrappers
- `shared/api/http.ts` — the one fetch wrapper (`request<T>`, plus `HttpError` with `status` and `NetworkError`). UI code branches on status codes, never on error bodies
- `features/auth/` — the auth core: `api/authApi.ts` (public endpoints), `api/accountApi.ts` (bearer endpoints, `signOut`), `authorizedRequest.ts` (bearer + single-flight silent refresh, cross-tab Web Lock so a refresh token is never replayed), `session.ts` (localStorage session store, `useSession()` via `useSyncExternalStore`), `schemas.ts` (zod; `PASSWORD_RULES` mirrors the backend `StrongPasswordValidator`)
- `features/auth/oauthFlow.ts` — sign-in on the way to another application: `?flow=oauth&request=…` on the sign-in and sign-up pages. There they start a browser session instead of storing tokens, then go back to `/oauth2/authorize`
- Forms use react-hook-form + zod through `components/form/FormTextField`; form-level errors use `FormAlert` (`role="alert"`)
- Sign in, the two-step code page, sign up, forgot/reset password, verify email, the OAuth callback, the OAuth consent, error and signed-out pages and the account Profile, Security, Sessions, Connected apps and API keys screens talk to the backend; so do the admin Overview, Users, User detail, Sessions, Organizations, Roles, Audit Log, JWKS, Applications, API Keys, Settings and Webhooks screens (`features/admin/api/adminApi.ts`, `components/AdminList.tsx`; data loads through `shared/hooks/useResource.ts`). The passkey, SSO, onboarding and mobile screens are still static mockups. An admin or account mockup must pass `sampleData` to its shell, which labels it. Tokens live in `localStorage` until the planned BFF moves them into HttpOnly cookies
- `shared/config/env.ts` — normalizes `VITE_API_BASE_URL` (trailing-slash handling)
- `shared/types/` — TypeScript contracts shared across features
- Path alias `@` resolves to `./src` (e.g., `@/features/auth`)

## Conventions

### Backend
- **Test naming**: `{ClassName}Test` for unit tests, `{ClassName}IntegrationTest` for Spring/DB/HTTP tests
- **Test method naming**: `test{Scenario}{ExpectedOutcome}` (e.g., `testGeneratesAnEphemeralKeyWhenNothingIsConfigured`)
- Unit tests use H2 in-memory DB; prefer self-contained H2-backed integration tests when possible, and use Testcontainers only when the external dependency is the thing under test
- Password-reset tests use the stubbed mail service and the H2-backed integration path; no external SMTP server is required
- MockMvc never makes the server's second trip to the error page. Check error statuses that must reach the browser on a real port, as `PublicErrorStatusIntegrationTest` does
- Test packages mirror production packages exactly
- Class names are explicit and long: `PublicMetaController`, `SignupRequest`, `RsaKeyService`

Note: the current auth integration test is H2-backed and does not require Docker.

- CI: `.github/workflows/backend.yml` runs `./gradlew test` on JDK 25 on every PR that touches `src/`, the Gradle build files or the wrapper, and on pushes to `main`. Test reports are uploaded as an artifact when it fails

### Frontend
- All HTTP calls go through `shared/api/http.ts` (`request<T>`), or `authorizedRequest` for bearer calls — no inline `fetch` in components
- Tests hit the MSW fake backend (`src/test/msw/handlers.ts`, overridden per test with `server.use`); unhandled requests fail the test
- Browser tests in `e2e/` run against `vite preview` with a stateful fake API (`e2e/support/fakeBackend.ts`: token rotation, single-use refresh tokens with reuse detection, session revocation). Use the `test`/`expect` from `e2e/support/fixtures.ts`; a test fails if the app calls an endpoint the fake doesn't handle
- CI: `.github/workflows/frontend.yml` runs lint, typecheck, unit tests (including the axe route check), build and Playwright on every PR that touches `frontend/`. There is no backend CI workflow yet
- Feature API modules live at `features/<name>/api/`
- TypeScript strict mode is enforced; no `any` unless justified
- `npm run typecheck` checks `tsconfig.app.json` and `tsconfig.node.json` explicitly (plain `tsc --noEmit` on the root config checks nothing)

### Frontend Accessibility (WCAG 2.2 AA)
- `src/app/routes.a11y.test.tsx` renders **every route** and fails on any axe-core WCAG A/AA violation. Add new routes to its `PAGES` list
- jsdom can't judge colour contrast, and axe in a browser can't either, because every page sits on a gradient. Keep text on the `fg-*` tokens: `fg-3` is the faintest allowed (>= 4.5:1). Use `--color-danger-text` for red text, and `--color-danger` only for dots and borders
- Components enforce names through their types: an icon-only `Button` needs `aria-label`; `Toggle`, `Tabs`, `Segmented` and `SelectList` need a `label`
- Use the shared patterns, not hand-rolled ones: `Modal` (focus trap, Escape, focus restore), `Tabs` (arrow keys), `SelectList` (list/detail with `aria-current`). Never put `onClick` on a `div` or `span`
- Pages with navigation render `SkipLink` and give `<main>` the `MAIN_CONTENT_ID`; nav links set `aria-current="page"`
- `eslint-plugin-jsx-a11y` is not used: it doesn't support ESLint 10 yet

### Docs-First Contract
HTTP endpoints are documented in `docs/architecture/api-endpoints.md` before implementation. Update the contract doc first, then write code to match.

### Architecture Docs
`docs/architecture/` contains 13 living design documents (auth, security, JWT/JWKS flow, database, state machine, logging, deployment, CI/CD, etc.). Read relevant docs before implementing a new feature or changing a cross-cutting concern. `docs/dev/contract-governance.md` covers the contract-first workflow in detail.

### Code Review Guidelines
`.github/instructions/instructions.md` contains code review expectations (senior-engineer tone, SOLID/DRY focus). PRs use the template at `.github/PULL_REQUEST_TEMPLATE.md`.
