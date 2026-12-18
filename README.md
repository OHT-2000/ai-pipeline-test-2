# Marketplace

A local-development proof of concept for a small online marketplace. Sellers publish
fixed-price listings or auctions, buyers place orders and bids, and the platform handles
payments (simulated), ratings, inquiries, comments, moderation, privacy requests and admin
reporting.

The project is a full-stack application with a Spring Boot backend, a React frontend, and a
Docker Compose stack for local runs. It is intended for local development and demonstration,
not production deployment.

## What is included

- **Identity and access**: registration, login, refresh sessions, roles (`USER`, `SELLER`,
  `MODERATOR`, `ADMIN`), consent records and contact-sharing preferences.
- **Selling and catalog**: listing drafts, publication, categories, image uploads, search and
  listing detail pages.
- **Trading**: fixed-price buy-now, auctions, bids, orders, simulated payments, receipts,
  ratings and ledger entries.
- **Communication and community**: buyer/seller inquiry threads and listing comments.
- **Trust and safety**: reports, listing takedowns, user suspension and an immutable
  moderation/audit history.
- **Privacy**: data export requests and erasure requests with a cancellation grace period.
- **Marketing and insight**: scheduled banners, daily business metrics, Prometheus metrics and
  Grafana dashboards.
- **Demo data**: an optional repeatable Flyway seed with users, listings, auctions, orders,
  inquiries, moderation history and metrics.

## Tech stack

| Layer | Technology |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2, Spring Modulith, Spring Security, Flyway |
| Database | PostgreSQL 16 |
| Frontend | React 18, TypeScript, Vite, TanStack Query, Tailwind CSS |
| Local stack | Docker Compose, nginx |
| Observability | Micrometer, Prometheus, Grafana |
| Tests | JUnit 5, Testcontainers, Vitest, Testing Library, Playwright |

## Repository layout

```text
backend/                 Spring Boot application and Flyway migrations
frontend/                React single-page application
infra/                   Docker Compose, nginx, Prometheus and Grafana configuration
docs/                    Operational notes, including demo accounts
specifications/          Approved business, architecture, data and API contracts
development/             Delivery reports and native-development state
pipeline/                OpenHands software delivery pipeline
README-OPENHANDS.md      Pipeline and agent workflow documentation
```

Backend code is organised by business module under
`backend/src/main/java/com/marketplace/`: `identity`, `access`, `selling`, `catalog`,
`trading`, `communication`, `community`, `trust`, `privacy`, `marketing`, `insight` and
`platform`. Module boundaries are covered by an ArchUnit test.

## Prerequisites

For the Docker Compose quick start:

- Docker with the Compose plugin

For local backend development:

- JDK 21
- Maven 3.9+
- PostgreSQL 16, or a PostgreSQL container

For local frontend development:

- Node.js 20.19+ and npm

## Quick start with Docker Compose

From the repository root:

```bash
docker compose -f infra/docker-compose.yml up --build
```

Then open:

- Application: <http://localhost:8080>
- Health check: <http://localhost:8080/health>
- Prometheus: <http://localhost:9090>
- Grafana: <http://localhost:3000> (default login `admin` / `marketplace`)

The compose stack starts PostgreSQL, the backend, the nginx-served frontend, Prometheus and
Grafana. The backend waits for PostgreSQL, and the frontend waits for the backend health check.

The compose stack loads deterministic demo data by default. All demo accounts use the password
`DemoPass!2026`:

| Role | Email |
| --- | --- |
| Admin | `admin@demo.marketplace` |
| Moderator | `moderator@demo.marketplace` |
| Seller | `mara.seller@demo.marketplace` |
| Seller | `jonas.seller@demo.marketplace` |
| Buyer | `lea.buyer@demo.marketplace` |
| Buyer | `timo.buyer@demo.marketplace` |

See [docs/runbook.md](docs/runbook.md) for the flows each account demonstrates.

### Start with an empty marketplace

```bash
SPRING_FLYWAY_LOCATIONS=classpath:db/migration \
docker compose -f infra/docker-compose.yml up --build
```

If the PostgreSQL volume already contains demo data, remove the local volumes first:

```bash
docker compose -f infra/docker-compose.yml down -v
```

`down -v` deletes the local database, uploaded media, Prometheus data and Grafana data.

### Change exposed ports

The compose stack supports these environment variables:

```bash
FRONTEND_PORT=8081 PROMETHEUS_PORT=9091 GRAFANA_PORT=3001 \
docker compose -f infra/docker-compose.yml up --build
```

### Windows PowerShell: run the app stack only

This starts PostgreSQL, the backend and the frontend, waits for the frontend health check,
and binds the published port to localhost only:

```powershell
Set-Location C:\GIT\ai-pipeline-test-2
$env:FRONTEND_PORT = '127.0.0.1:8080'
docker compose -p marketplace-test-2 -f .\infra\docker-compose.yml up -d --build --wait frontend
```

Open <http://127.0.0.1:8080> afterwards.

- `-p marketplace-test-2` names the Compose project.
- `up ... frontend` starts the frontend and its dependencies, but not Prometheus or Grafana.
- `--wait` returns after the frontend health check passes.
- `FRONTEND_PORT=127.0.0.1:8080` publishes the frontend on loopback only.

Stop and remove the stack with:

```powershell
docker compose -p marketplace-test-2 -f .\infra\docker-compose.yml down
```

Add `-v` to `down` only when you also want to delete the local database and media volumes.

## Local backend development

The backend uses the `local` Spring profile for development. Outside that profile, startup
fails fast unless `JWT_SECRET` and `DB_PASSWORD` are provided as environment variables. This is
intentional.

1. Start PostgreSQL. The compose file does not publish the database port, so use a separate
   container for local backend development:

   ```bash
   docker run --rm --name marketplace-postgres \
     -e POSTGRES_DB=marketplace \
     -e POSTGRES_USER=marketplace \
     -e POSTGRES_PASSWORD=marketplace \
     -p 5432:5432 \
     -v marketplace-postgres-data:/var/lib/postgresql/data \
     -d postgres:16-alpine
   ```

2. Start the backend:

   ```bash
   cd backend
   SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
   ```

   The backend listens on <http://localhost:8080>. Flyway applies the schema automatically.

   To load the demo seed outside Docker as well:

   ```bash
   cd backend
   SPRING_PROFILES_ACTIVE=local \
   SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/demo \
   mvn spring-boot:run
   ```

3. Check the API:

   ```bash
   curl http://localhost:8080/api/v1/health
   ```

If you use an IDE, add `SPRING_PROFILES_ACTIVE=local` to the run configuration's environment
variables. For a non-local profile, also provide `JWT_SECRET` and `DB_PASSWORD`.

## Local frontend development

Install dependencies and start Vite:

```bash
cd frontend
npm ci
npm run dev
```

Vite serves the UI at <http://localhost:5173>. The frontend calls the API through the relative
base path `/api/v1`. The nginx frontend in the compose stack provides that proxy; for
API-backed flows, run the full compose stack or put an equivalent proxy in front of Vite.

Build the production bundle with:

```bash
cd frontend
npm run build
```

## Configuration

The most useful backend environment variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | none | Use `local` for local development |
| `DB_URL` | `jdbc:postgresql://localhost:5432/marketplace` | JDBC connection URL |
| `DB_USER` | `marketplace` | Database user |
| `DB_PASSWORD` | `marketplace` in local; required outside local | Database password |
| `JWT_SECRET` | synthetic local value; required outside local | JWT signing secret |
| `SERVER_PORT` | `8080` | Backend HTTP port |
| `MEDIA_ROOT` | `/data/media` | Uploaded media directory |
| `COOKIE_SECURE` | `true` | `Secure` flag on the refresh cookie |
| `APP_ALLOWED_ORIGINS` | localhost origins | Allowed browser origins |
| `SPRING_FLYWAY_LOCATIONS` | `classpath:db/migration` | Add `classpath:db/demo` for demo data |
| `MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL` | empty | Grant `ADMIN` to an existing registered account |

Do not use the synthetic local JWT secret or local database password outside local
development.

## Database and demo data

Flyway migrations live in `backend/src/main/resources/db/migration`. The schema is applied
automatically on backend startup.

The demo seed lives in `backend/src/main/resources/db/demo/R__demo_seed.sql`. It is a
repeatable migration and is only loaded when `classpath:db/demo` is part of
`SPRING_FLYWAY_LOCATIONS`. The compose stack enables it by default; tests and default runs do
not.

## Tests

Backend tests use Testcontainers and require Docker:

```bash
cd backend
mvn test
```

Frontend checks:

```bash
cd frontend
npm run lint
npm run typecheck
npm test -- --run
```

End-to-end tests use Playwright:

```bash
cd frontend
npm run test:e2e:install
npm run test:e2e
```

## Troubleshooting

**`Missing required configuration outside the local profile: [JWT_SECRET, DB_PASSWORD]`**

The backend was started without the `local` profile. Either activate it:

```bash
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

or provide `JWT_SECRET` and `DB_PASSWORD` explicitly for the profile you are using.

**Backend cannot connect to PostgreSQL**

Check that PostgreSQL is running on `localhost:5432`, or set `DB_URL`, `DB_USER` and
`DB_PASSWORD` to the correct values.

**Port 8080 is already in use**

Set `FRONTEND_PORT` for the compose stack, or set `SERVER_PORT` for a local backend.

**Demo data is missing**

Rebuild the backend image and confirm the demo Flyway location is enabled:

```bash
SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/demo \
docker compose -f infra/docker-compose.yml up --build
```

If the database volume predates the seed and you want a clean run, use `down -v` first.

## Further documentation

- [docs/runbook.md](docs/runbook.md) — demo accounts, admin bootstrap and local operations
- [specifications/architecture.md](specifications/architecture.md) — architecture and module boundaries
- [specifications/contracts/api-v1.md](specifications/contracts/api-v1.md) — HTTP API contract
- [specifications/business-rules.md](specifications/business-rules.md) — business rules
- [README-OPENHANDS.md](README-OPENHANDS.md) — OpenHands delivery pipeline and agent workflow
