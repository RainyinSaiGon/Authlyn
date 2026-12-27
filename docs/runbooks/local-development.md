# Local Development Setup

This guide describes how to set up the Authlyn development environment locally.

## Prerequisites

- **Java 25** – Download from [oracle.com](https://www.oracle.com/java/technologies/downloads/)
- **Node.js 22** and **npm** – Download from [nodejs.org](https://nodejs.org/)
- **Docker Desktop** or equivalent – For Redis, Mailpit and optional PostgreSQL
- **PostgreSQL 18+ with pgvector** – In Docker or on Neon (cloud)
- **Git**

## Technology Stack

- **Backend**: Spring Boot 4, Gradle, PostgreSQL, Redis, JWT/JWKS, Flyway migrations
- **Frontend**: React, Vite, TypeScript
- **Infrastructure**: Docker Compose (local), Flyway (schema management)

## Database Setup

### Option 1: Local PostgreSQL (Docker)

The image must include pgvector, because a migration creates the `vector` extension.

```bash
docker run -d --name authlyn-postgres -e POSTGRES_DB=authlyn -e POSTGRES_USER=authlyn -e POSTGRES_PASSWORD=authlyn -p 5432:5432 pgvector/pgvector:pg18
```

**Connection string**:

```text
jdbc:postgresql://localhost:5432/authlyn
User: authlyn
Password: authlyn
```

### Option 2: Cloud PostgreSQL (Neon)

1. Create a free account at [neon.tech](https://neon.tech)
2. Create a project and database
3. Copy the connection string (it will have the format `postgresql://user:password@host/database`)

**Advantage**: No local infrastructure needed; connection pooling included.

## Redis and Mailpit Setup

Redis holds session state. Mailpit is a local inbox that catches the emails Authlyn sends. Start both with Docker Compose:

```bash
docker compose up -d
```

Redis runs on `localhost:6379`. Read the emails at `http://localhost:8025`.

## Environment Configuration

### 1. Create `.env` file

Copy the example and fill in your database credentials:

```bash
cp .env.example .env
```

### 2. Set these values

[`.env.example`](../../.env.example) lists every setting. For the local database above, change these:

```properties
AUTHLYN_DB_URL=jdbc:postgresql://localhost:5432/authlyn
AUTHLYN_DB_USERNAME=authlyn
AUTHLYN_DB_PASSWORD=authlyn
```

The admin assistant indexes its documents at startup and needs an OpenAI key. Without a key, the backend only starts if you also add this line, spelled as shown:

```properties
authlyn.chatbot.index-on-startup=false
```

**Note**: Never commit `.env` to version control. `.gitignore` already excludes it.

## Running the Backend

### 1. Start Infrastructure

```bash
docker start authlyn-postgres   # only if you use the local database
docker compose up -d
```

### 2. Run Spring Boot Application

Spring doesn't read `.env` by itself. `SPRING_CONFIG_IMPORT` tells it to. Run these from the project folder.

Windows PowerShell:

```powershell
$env:SPRING_CONFIG_IMPORT = "optional:file:.env[.properties]"
.\gradlew.bat bootRun
```

macOS or Linux:

```bash
export SPRING_CONFIG_IMPORT="optional:file:.env[.properties]"
./gradlew bootRun
```

The backend runs on `http://localhost:8080` by default.

### 3. Verify Backend is Running

```bash
curl http://localhost:8080/actuator/health
```

Expected response:

```json
{"groups":["liveness","readiness"],"status":"UP"}
```

`DOWN` usually means that PostgreSQL, Redis or Mailpit isn't running.

## Running the Frontend

### 1. Install Dependencies

```powershell
cd frontend
npm install
```

### 2. Start Development Server

```powershell
npm run dev
```

Frontend runs on `http://localhost:5173` (Vite default).

### 3. Build for Production

```powershell
npm run build
npm run preview
```

## Running Tests

### Backend Unit Tests

```bash
# Run all tests
./gradlew test

# Run a specific test class
./gradlew test --tests LoginServiceTest

# Run matching test methods
./gradlew test --tests "LoginServiceTest.test*"
```

### Backend Integration Tests

They use an in-memory H2 database, so `./gradlew test` runs them without Docker. H2 doesn't run the Flyway migrations, so check migrations against PostgreSQL.

For details on test structure and naming conventions, see [Testing Baseline](../tests/testing-baseline.md).

### Frontend Tests

```bash
cd frontend
npm run test
npx playwright install chromium   # first run only
npm run test:e2e
```

## Debugging

### Backend Debugging

Enable debug mode:

```powershell
# macOS/Linux
JAVA_DEBUG_OPTS="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=5005" ./gradlew bootRun

# Windows PowerShell
$env:JAVA_DEBUG_OPTS="-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=5005"
.\gradlew.bat bootRun
```

Then attach your IDE debugger to `localhost:5005`.

### Viewing Logs

Backend logs are sent to `stdout` by default. To enable file logging, add to `application.yml`:

```yaml
logging:
  level:
    com.authlyn: DEBUG
  file:
    name: logs/authlyn.log
```

### Inspecting Database

Connect with any PostgreSQL client:

```bash
psql postgresql://authlyn:authlyn@localhost:5432/authlyn
```

View pending Flyway migrations:

```sql
SELECT * FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 10;
```

### Making Yourself a Platform Admin

The admin console (`/admin`) needs a platform admin.

1. Sign up, and confirm your email with the link in Mailpit (`http://localhost:8025`).
2. Set `AUTHLYN_BOOTSTRAP_ADMIN_EMAILS` in `.env` to your address.
3. Restart the backend and sign in again.

### Inspecting Redis

```bash
redis-cli
> ping
PONG
> keys *
> get <key>
```

Or use a UI tool like [RedisInsight](https://redis.com/redisinsight/).

## Common Issues

### `.env` Settings Are Ignored

**Symptom**: The backend fails to create `dataSource`, although `.env` has the database settings

**Solution**: Set `SPRING_CONFIG_IMPORT` in the same terminal, or in your IDE's run configuration. See [Run Spring Boot Application](#2-run-spring-boot-application).

### Startup Fails While Calling OpenAI

**Symptom**: `com.openai.errors...` in the startup log

**Solution**: Set a working `OPENAI_API_KEY`, or add `authlyn.chatbot.index-on-startup=false` to `.env`.

### PostgreSQL Connection Refused

**Symptom**: `org.postgresql.util.PSQLException: Connection to localhost:5432 refused`

**Solution**:

1. Check if PostgreSQL is running: `docker ps | grep postgres`
2. Check connection string in `.env`
3. Verify credentials are correct

### Redis Connection Refused

**Symptom**: `io.lettuce.core.RedisConnectionException: Unable to connect`

**Solution**:

1. Check if Redis is running: `docker ps | grep redis`
2. Check `AUTHLYN_REDIS_HOST` and `AUTHLYN_REDIS_PORT` in `.env`
3. Restart Redis: `docker compose restart redis`

### Flyway Migration Failure

**Symptom**: `org.flywaydb.core.api.FlywayException: Validate failed`

**Solution**:

1. Check pending migrations: `docker logs authlyn-postgres` (or check PostgreSQL logs)
2. Review migration scripts in `src/main/resources/db/migration/`
3. If schema is corrupted, drop and recreate the database (backup first!):

   ```sql
   DROP DATABASE authlyn;
   CREATE DATABASE authlyn;
   ```

   Then restart the application to re-run migrations.

## IDE Setup

### IntelliJ IDEA

1. **Import Project**: `File` → `Open` → Select `build.gradle`
2. **Configure JDK**: `File` → `Project Structure` → `Project` → Set JDK 25
3. **Run Configuration**:
   - Click `Run` → `Edit Configurations`
   - Select `bootRun` or create a Gradle run config
   - Add the environment variable `SPRING_CONFIG_IMPORT=optional:file:.env[.properties]`
   - Add VM options: `-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=5005` (for debugging)

### VS Code

1. **Install extensions**:
   - Extension Pack for Java
   - Spring Boot Extension Pack
   - REST Client
2. **Open folder**: `code .`
3. **Run backend**: Terminal → Run Task → `gradle: bootRun`

## Cleanup

### Stop All Services

```bash
docker compose down
docker stop authlyn-postgres
```

### Full Reset (Database/Redis)

```bash
docker compose down -v               # -v removes volumes
docker rm -f -v authlyn-postgres     # deletes the local database
docker compose up -d
```

Then create the database again with the command in [Database Setup](#database-setup).

### Clean Gradle Cache

```bash
./gradlew clean
```

## Next Steps

- Review [Testing Baseline](../tests/testing-baseline.md) to understand test structure and conventions
- Review [Architecture](../architecture/index.md) to understand module contracts
- Check [Repository Layout](../README.md) for documentation organization
