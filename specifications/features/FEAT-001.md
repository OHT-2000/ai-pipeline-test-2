# FEAT-001 — Platform foundation, error model and persistence baseline

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (content complete including v2 UX; baseline-4 candidate pending Product Owner approval)
- Business owner / source references: SRC-1 (tech stack, Result pattern, NFRs); PM
- Depends on (FEAT IDs): none
- Requirement / RULE / NFR IDs: FR-101…FR-109, RULE-101…RULE-106, NFR-003…NFR-008, NFR-010, NFR-011 (deferred), NFR-012, NFR-014, NFR-015, ADR-001…ADR-003, DB-021, DB-026, DB-027

## 1. Business objective and boundaries (BA)
Every other feature needs one consistent way to build, run, fail and persist. This feature delivers the
engineering baseline so that later slices add business behaviour without re-deciding error shapes, money
representation, configuration or database evolution.

In scope: Maven project, Spring Boot application skeleton, Result/error model, RFC 7807 rendering,
correlation ids, Flyway baseline migration, PostgreSQL connection, local media storage adapter configuration,
health endpoints, local compose stack, test harness (Testcontainers), static analysis and coverage gates.

Exclusions: no business endpoints, no authentication, no UI, no production deployment, no production
monitoring backend. Local Prometheus and Grafana compose services are included by FR-108. Domain modules
are created as empty packages.

## 2. Functional requirements and workflows (BA)
- **FR-101** The build produces one executable jar and one container image from a clean checkout.
- **FR-102** `GET /api/v1/health` returns service and database status; it is anonymous and cheap.
- **FR-103** Every failed request returns `application/problem+json` with a stable `code`, HTTP status,
  `instance` equal to the correlation id, and no internal detail.
- **FR-104** Every request has a correlation id: accepted from `X-Correlation-Id` when it is a UUID,
  otherwise generated; it is echoed in the response and in all log lines for that request.
- **FR-105** Business rejections are returned through `Result.Err`; controllers never throw for expected
  outcomes and never hand-build error bodies.
- **FR-106** Application configuration comes only from environment variables with documented defaults for
  local development; startup fails fast when a required secret is missing outside the `local` profile.
- **FR-107** Schema changes are applied by Flyway at startup; the application reports not-ready when
  migration fails.
- **FR-108** The repository provides `infra/docker-compose.yml` starting PostgreSQL, backend,
  frontend-proxy, Prometheus and Grafana so a developer can run the whole stack locally.
- **FR-109** The build verifies Spring Modulith module boundaries and fails on cycles or illegal
  cross-module access.

Normal flow (developer): clone → `docker compose up` → application migrates → `/api/v1/health` returns UP.
Failure flow: database unreachable → health returns 503 with `MARKETPLACE_DEPENDENCY_UNAVAILABLE` on API
calls and readiness DOWN; migration failure → application exits non-zero.

## 3. Business rules and edge cases (BA)
Applies RULE-101 (uniform errors), RULE-102 (money type available as a shared value object), RULE-103
(UTC clock port), RULE-104 (Result pattern), RULE-105 (idempotency store and filter available for later
features), RULE-106 (rate-limit filter available, disabled until a feature enables it).

Edge cases: malformed JSON body → 400 `MARKETPLACE_VALIDATION_FAILED`; unknown path → 404
`MARKETPLACE_NOT_FOUND`; wrong HTTP method → 405 with `code=MARKETPLACE_METHOD_NOT_ALLOWED` (added to the
catalogue in this feature); oversized body → 413 `MARKETPLACE_PAYLOAD_TOO_LARGE`.

## 4. Acceptance criteria (BA)
- **AC-001** `GET /api/v1/health` returns `200` with `{"status":"UP","db":"UP"}` when the database is
  reachable, and `503` with `db:"DOWN"` when it is not.
- **AC-002** A request to an unknown path returns `404`, `Content-Type: application/problem+json`, a
  `code` present in `contracts/error-codes.md`, and no stack trace, SQL or class name in the body.
- **AC-003** A request with an invalid body returns `400 MARKETPLACE_VALIDATION_FAILED` with `errors[]`
  naming the offending fields.
- **AC-004** A use case returning `Result.Err` produces the declared HTTP status and code without throwing
  (verified by a test that asserts no exception escapes the service and the response is problem+json).
- **AC-005** Flyway applies all migrations from an empty database; `flyway_schema_history` contains every
  version and a second application run applies none.
- **AC-006** All timestamps in responses are UTC ISO-8601 with `Z`; all money values are `amountMinor` +
  `currency`, verified by serialization tests for `Money` and `Instant`.
- **AC-007** A contract test compares every request mapping exposed by the FEAT-001 application with
  `contracts/api-v1.md` and fails when an implemented route is absent from the contract or when the
  contract entry for that route differs. Later features extend the test with their own routes.
- **AC-008** An unhandled runtime exception returns `500 MARKETPLACE_INTERNAL_ERROR`, includes the
  correlation id in `instance`, and logs the stack trace server-side only.
- **AC-019** The backend OWASP dependency-check runs in the build and fails on a dependency with CVSS ≥ 7.
  No high or critical finding is waived without a recorded Product Owner decision. The frontend audit gate
  is verified by the FEAT-002 dependency-audit criterion.
- **AC-161** Spring Modulith verification fails when a module cycle or an illegal cross-module dependency
  is introduced, and passes on the empty module baseline.
- **AC-198** `docker compose up` starts PostgreSQL, backend, frontend proxy, Prometheus and Grafana, and
  `/api/v1/health` through the proxy returns `200` with `status=UP` (FR-108).
- **AC-199** A request carrying a valid UUID `X-Correlation-Id` echoes it unchanged; a missing or invalid
  value generates a UUID; every log line for the request carries the same id (FR-104).
- **AC-200** Outside the `local` profile, startup fails with a non-zero exit when a required secret is
  absent; the local defaults are documented and allow startup (FR-106).
- **AC-201** A clean build produces one executable jar and one container image (FR-101).

## 5. Architecture and interface contracts (Architect)
Components: `platform` (Result, DomainError, advice, correlation filter, clock, idempotency filter,
rate-limit filter, Money), `infrastructure` (datasource, Flyway, storage client), build and compose files.
Contracts: `contracts/error-codes.md` (all codes used later), `contracts/api-v1.md` §2.
Trust boundary: no authenticated surface in this feature; actuator endpoints are network-restricted.
Failure behaviour: database down → 503 + readiness DOWN; storage misconfigured → startup warning, uploads
unavailable until FEAT-005. ADR-001 (modular monolith), ADR-002 (PostgreSQL/Flyway/money), ADR-003 (Result
and problem details).

## 6. Persistence and migration (Database Expert)
`V001__platform_foundation.sql`: `citext`, `pgcrypto`, `reject_mutation()`, `audit_log` (DB-021),
`idempotency_key` (DB-026), `scheduled_job_run` (DB-027). `audit_log.actor_id` and
`idempotency_key.user_id` are created without foreign keys in V001; V002 adds those foreign keys after
`app_user` exists. All additive; no data backfill. Indexes: audit target/actor/created, idempotency age,
job run name/date. Recovery: forward-only; a failed migration stops startup.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/pom.xml`, `backend/src/main/java/com/marketplace/platform/**`,
`backend/src/main/resources/application.yml`, `backend/src/main/resources/db/migration/V001__*.sql`,
`backend/src/test/java/com/marketplace/platform/**`, `infra/docker-compose.yml`, `infra/nginx.conf`,
`backend/Dockerfile`, `frontend/Dockerfile`.
Steps: (1) Maven project with Spring Web, Validation, Data JPA, Flyway, Actuator, Testcontainers, JaCoCo,
Checkstyle, PMD, SpotBugs, ArchUnit; (2) `Result`/`DomainError`/advice + correlation filter; (3) `Money`
value object and Jackson serializer; (4) Flyway migration and datasource config; (5) health endpoint and
actuator config; (6) compose stack and Dockerfiles; (7) test harness base class with PostgreSQL container.
Discretion: exact package-private helper classes, log encoder choice, actuator exposure list.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-101 | AC-001 | health with DB up / DB stopped | 200 UP / 503 DOWN |
| TEST-102 | AC-002 | GET /api/v1/nope | 404 problem+json, registered code |
| TEST-103 | AC-003 | POST invalid body | 400 + errors[] |
| TEST-104 | AC-004 | use case returning Err | declared status, no exception |
| TEST-105 | AC-005 | migrate empty DB twice | all versions once, second run no-op |
| TEST-106 | AC-006 | serialize Money/Instant | `amountMinor`, `Z` suffix |
| TEST-107 | AC-007 | compare routes to contract | no missing endpoint |
| TEST-108 | AC-008 | forced exception | 500 + correlation id, stack only in logs |
| TEST-109 | AC-019 | inject high/CVSS dependency | backend dependency check fails |
| TEST-110 | AC-161 | introduce module cycle/illegal import | Spring Modulith verification fails |
| TEST-111 | AC-198 | compose up, health through proxy | five services up, 200 UP |
| TEST-112 | AC-199 | valid/missing/invalid correlation id | echo/generate, same id in logs |
| TEST-113 | AC-200 | start without required secret outside local | non-zero exit |
| TEST-114 | AC-201 | clean package and image build | jar and image produced |
Checks: `backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-001`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`compose-config` = `docker compose -f infra/docker-compose.yml config --quiet`.
Prerequisites: JDK 21, Maven 3.9, Docker daemon (Testcontainers). **Not available in this Cloud sandbox
(Q-009); checks are executable in the intended CI/dev image.**

## 9. Definition of done
Quality gate: backend build, tests, static analysis and domain/application coverage follow NFR-007;
AC-001…AC-008, AC-019, AC-161 and AC-198…AC-201 verified by automated tests; the checks pass; no blocker/major
review findings; the migration applies from empty; no specification or plan edits.

## 10. Open questions and review status (PM)
No blocking question. Environment prerequisite recorded as Q-009. **Q-014 answered 2026-12-13**:
compose includes Prometheus and Grafana with the overview dashboard and 15-day raw metric retention
(ADR-013). Review: same-session QA pass; no independent specification-review report exists.

## 11. UX/UI specification (UX expert)

- **UI impact:** N/A - `ui_required = false`. This feature has no user-facing screen or interaction.
- **UX acceptance IDs:** none.
- **Note:** the health endpoint and error envelope are consumed by the UI foundation (FEAT-002), but the
  rendered behaviour is specified and reviewed there.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- No UX/UI Expert gate is required because the feature has no user-facing surface.
- Any candidate change invalidates all previous reviews.
