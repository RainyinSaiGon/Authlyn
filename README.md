<!-- markdownlint-disable MD033 MD041 -->
<p align="center">
  <img src="./design/ds/Logo-transparent.png" alt="Authlyn logo" width="280" />
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-green.svg" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/Java-25-orange.svg" alt="Java 25" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.0-brightgreen.svg" alt="Spring Boot 4.0.5" />
  <img src="https://img.shields.io/badge/Build-Gradle-02303A.svg" alt="Gradle" />
</p>
<!-- markdownlint-enable MD033 -->

Authlyn is an identity and access management platform. People sign in to it, and other applications can use it to sign their users in through OpenID Connect. The backend is Spring Boot and the frontend is React.

![Authlyn's admin webhooks page, with the page where a user lets another application use their account in front](docs/images/authlyn-screens.webp)

[Architecture](docs/architecture/index.md) · [Docs](docs/README.md) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md) · [License](LICENSE)

## What works

**Accounts**

- Sign-up, email verification, sign-in, password change and password reset
- Two-step sign-in with an authenticator app and recovery codes
- A list of signed-in devices, each of which can be signed out
- API keys limited to chosen scopes, for a user's own scripts
- Google and GitHub sign-in, once you configure their credentials

**Sign-in for other applications**

- OAuth 2.1 and OpenID Connect: authorization code flow with PKCE, a permission page, ID tokens, refresh tokens and sign-out
- Token revocation, introspection, and client credentials for services
- A page where users see connected applications and remove their access

**Administration**

- Organizations, members and roles
- An admin console for users, sessions, applications, API keys, webhooks and the audit log
- Webhooks signed with Authlyn's published keys, with automatic retries
- An optional AI assistant for admins, which needs an OpenAI key

**Security details**

- Refresh tokens rotate, and reusing an old one ends the whole session. Rotation is safe under concurrent requests.
- Login is limited to 10 attempts per 15 minutes for each client. The count is in Redis, so it holds across instances.

## Project status

Authlyn is a portfolio project, still in progress and not hosted anywhere.

- The OpenID conformance suite has not been run. Sign-in for other applications was tried with a sample application.
- Google and GitHub sign-in have not been tried with real accounts.
- The passkey, SSO, onboarding and mobile screens are mockups.

The [task list](docs/tasks/README.md) shows what is planned.

## Tech stack

- **Backend:** Java 25, Spring Boot 4, Spring Security, Spring Authorization Server, Flyway
- **Data:** PostgreSQL with pgvector, Redis
- **Frontend:** React 19, TypeScript, Vite, Tailwind CSS
- **Tests:** JUnit, Vitest, Playwright

## Run it locally

You need Java 25, Node.js 22 and Docker.

1. Start PostgreSQL. A cloud database such as Neon also works, if it has the pgvector extension.

   ```bash
   docker run -d --name authlyn-postgres -e POSTGRES_DB=authlyn -e POSTGRES_USER=authlyn -e POSTGRES_PASSWORD=authlyn -p 5432:5432 pgvector/pgvector:pg18
   ```

2. Start Redis and Mailpit, a local inbox that catches Authlyn's emails.

   ```bash
   docker compose up -d
   ```

3. Copy `.env.example` to `.env` and set these values. Leave the last line out if you set `OPENAI_API_KEY`. Without a key, the app only starts with that line.

   ```properties
   AUTHLYN_DB_URL=jdbc:postgresql://localhost:5432/authlyn
   AUTHLYN_DB_USERNAME=authlyn
   AUTHLYN_DB_PASSWORD=authlyn
   authlyn.chatbot.index-on-startup=false
   ```

4. Start the backend from the project folder. The first line tells Spring to read `.env`.

   PowerShell:

   ```powershell
   $env:SPRING_CONFIG_IMPORT = "optional:file:.env[.properties]"
   .\gradlew.bat bootRun
   ```

   macOS or Linux:

   ```bash
   export SPRING_CONFIG_IMPORT="optional:file:.env[.properties]"
   ./gradlew bootRun
   ```

5. Start the frontend in a second terminal.

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

Then open:

- the app at `http://localhost:5173`
- the emails at `http://localhost:8025`
- the OpenID Connect settings at `http://localhost:8080/.well-known/openid-configuration`

To use the admin console, sign up and confirm your email. Then put your address in `AUTHLYN_BOOTSTRAP_ADMIN_EMAILS` in `.env`, restart the backend and sign in again.

Two-step sign-in needs `AUTHLYN_MFA_ENCRYPTION_KEY`. [`.env.example`](.env.example) explains it and the other settings.

## Run the tests

```bash
./gradlew test
```

```bash
cd frontend
npm run lint
npm run typecheck
npm run test
npx playwright install chromium
npm run test:e2e
```

## Repository layout

- `src/`: backend. Features are in `modules/`, and shared infrastructure is in `shared/`.
- `frontend/`: React app
- `docs/`: architecture, tasks, tests and runbooks
- `design/`: screen designs and the logo

[ARCHITECTURE.md](ARCHITECTURE.md) explains how the code is organized.

## License

MIT. See [LICENSE](LICENSE).
