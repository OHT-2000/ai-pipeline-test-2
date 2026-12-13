# Engineering standards

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval** (baseline-4 revision: migration ownership, dependency gate and token-contrast tests)
- Author: Tech Lead role pass. Sources: `SRC-1` NFRs ("human readable code", "DRY", "composition over
  deep inheritance", "Result pattern for predictable errors, exceptions for exceptional error"); `SRC-2`
  (Spring Modulith, DTO boundary, code-first ORM, local images, dependency vulnerability checks, Docker).
- Applies to every feature in `development/development-plan.json`.

## 1. Repository layout (proposed)

```
backend/
  pom.xml
  src/main/java/com/marketplace/<module>/{api,application,domain,infrastructure}/
  src/main/resources/{application.yml,db/migration/V*.sql}
  src/test/java/com/marketplace/<module>/...
frontend/
  package.json, vite.config.ts, tsconfig.json, eslint.config.js
  src/{app,components,features/<feature>,lib}/
infra/docker-compose.yml, infra/nginx.conf
specifications/ , development/
```

## 2. Java rules

### 2.1 Structure and naming
- Java 21, Spring Boot 3.3.x + Spring Modulith 1.2.x, Maven; no Lombok (explicit code beats magic
  annotations).
- Package by feature, then layer: `selling.api`, `selling.application`, `selling.domain`,
  `selling.infrastructure`. Domain code imports nothing from `api`, `infrastructure` or Spring.
- Each top-level package is a Spring Modulith module with an explicit allowed-dependency declaration where
  needed; `ApplicationModules.of(MarketplaceApplication.class).verify()` runs in the build and fails on
  cycles or illegal cross-module access.
- Classes: `PascalCase`, suffix by role (`ListingService`, `ListingController`, `ListingRepository`,
  `ListingJpaRepository`, `CreateListingCommand`, `ListingView`, `ListingStatus`).
- Methods: verbs in domain language (`placeBid`, `closeAuction`, `publishListing`), ≤ 20 lines preferred,
  ≤ 40 hard limit; ≤ 4 parameters, otherwise a command record.
- No abbreviations except `id`, `url`, `http`, `api`, `dto`, `db`.

### 2.2 Result pattern (NFR-006, RULE-104)
- Application services and domain factories return `Result<T>`; `Err` carries `DomainError(code, message,
  status, violations)` with a code from `contracts/error-codes.md`.
- Never throw for expected business outcomes; never return `null` for a failure.
- Exceptions are allowed only for: infrastructure faults, violated invariants that indicate a programming
  error, and framework callbacks. They surface as `500 MARKETPLACE_INTERNAL_ERROR`.
- Controllers do not build error responses themselves; the advice translates `Err`.
- `Optional` is used only for genuinely optional lookups inside a module, never as an error channel.

### 2.3 Composition and dependency injection (NFR-005)
- Prefer interfaces + delegation; no abstract base classes for entities, controllers or services.
- No inheritance hierarchies deeper than one level (ArchUnit test enforces ≤ 2 levels below `Object` in
  `domain` and `application`).
- Cross-module reuse goes through a published interface, not by extending another module's class.
- Inject dependencies through constructors against an interface, not by field injection or service lookup.
- Declare an explicit lifetime for every bean: singleton for stateless adapters and configuration,
  request scope only for collaborators that hold request data. The default is singleton; request scope
  must be justified in the class or module documentation.

### 2.4 DRY (NFR-004)
- Shared value objects: `Money`, `EmailAddress`, `PageRequest`, `PageResult`, `CorrelationId`.
- Shared behaviour lives in `platform` (error mapping, clock, idempotency, pagination) and is injected.
- Duplication across frontend features is extracted into `src/components` or `src/lib` on second use.
- Copying a rule's numeric constants into a second place is forbidden; constants live beside the rule
  they implement and are referenced by rule ID in a comment only when the mapping is not obvious.

### 2.5 Persistence and transactions
- `@Transactional` only in `application` services; controllers are never transactional.
- Repository ports in `domain`, JPA adapters in `infrastructure`; no JPA annotations in `domain`.
- Code-first JPA entities model the domain; Flyway migrations are the only mechanism that changes the
  schema. `spring.jpa.hibernate.ddl-auto=validate` in every shared environment; `create`/`update` is
  forbidden (NFR-015).
- Read queries use explicit projections; no entity graphs leaking into API DTOs. A JPA entity is never
  returned from a controller; map to a DTO at the API boundary (SRC-2).
- Migrations are forward-only, additive, reviewed; each schema-changing feature adds exactly one
  `V<nnn>__*.sql`; a feature with no schema change adds none.

### 2.6 Validation
- Bean Validation at the API edge for shape; domain invariants re-checked in the aggregate (never trust
  the edge alone). Money and date ranges validated in domain code with `Result`.

### 2.7 Logging and telemetry (NFR-008, RULE-1201)
- Structured JSON via the logging framework; fields: `timestamp`, `level`, `correlationId`, `route`,
  `status`, `durationMs`, `event`.
- Never log email, phone, display name, message bodies, tokens, password hashes or raw IPs.
- Business events are counted through `MetricRecorder`, not by parsing logs.

### 2.8 Tests
- JUnit 5 + AssertJ; Testcontainers for PostgreSQL and a JUnit `@TempDir` for the media root; no mocked
  repositories for integration behaviour (mocks only for third-party ports such as mail).
- Test classes tagged with the feature: `@Tag("feature-005")` so `-Dgroups=feature-005` runs the slice;
  shared/regression tests tagged `regression`.
- Naming: `methodUnderTest_condition_expectedOutcome`.
- Every acceptance ID appears in at least one test name or `@DisplayName`, e.g.
  `@DisplayName("AC-071: bid below minimum increment is rejected")`.
- Coverage: ≥ 80 % line coverage on `domain` and `application` packages (JaCoCo check).
- SSE tests assert event publication after commit and that no email/phone/user id appears in a payload.
- Comment and rating tests cover duplicate/unauthorized/soft-delete paths.

### 2.9 Static analysis and dependency security
- Checkstyle (Google style, 120 columns), PMD (best practices), SpotBugs (correctness) fail the build.
- ArchUnit enforces layer dependencies, no cyclic packages, no inheritance depth, no `java.sql` in
  `domain`; Spring Modulith verification enforces module boundaries.
- OWASP dependency-check runs in `verify` and fails on CVSS ≥ 7; frontend `npm audit --audit-level=high`
  fails on high/critical advisories (NFR-014, ADR-012).

## 3. TypeScript / React rules

- TypeScript `strict: true`; no `any` (use `unknown` + narrowing); no non-null assertion without a comment.
- Function components only, one component per file, file name = component name; hooks in `use*.ts`.
- Server state through TanStack Query; no `useEffect` data fetching. Live auction updates use a single
  `useAuctionEvents` hook with `EventSource` and a polling fallback; the REST snapshot is authoritative.
- All API calls go through `src/lib/apiClient.ts`; feature modules never call `fetch` directly.
- `ApiError` from `problem+json` is the only error shape; UI maps `code` → message.
- Forms: React Hook Form + Zod schema mirroring the API contract; validation messages are user-facing text.
- Accessibility: labelled inputs, `aria-live` for async errors, focus trap in dialogs, alt text required
  for images, keyboard-reachable controls (NFR-009). Rating stars and comment actions are keyboard
  operable and announce state changes.
- Styling: Tailwind utility classes; no inline styles except computed dimensions; design tokens in
  `tailwind.config.ts`; light and dark themes use the same semantic tokens (NFR-018).
- Tests: Vitest + React Testing Library + MSW for API; `axe` assertions on public pages.

## 4. Security rules

- No secret, token or credential in Git; configuration from environment variables.
- Parameterized SQL only; no string-concatenated queries.
- Authorize on the server for every request; the frontend hides UI but is never the control.
- Object keys and ids are opaque UUIDs; never expose sequential database ids.
- Uploaded content is validated by magic bytes, size and dimensions before use.
- Local media paths are server-generated, normalized and confined to `MEDIA_ROOT`; user filenames and
  `..` segments are rejected (ADR-005).
- SSE payloads contain only public auction state and masked display names; never email, phone or user id.
- Return the minimum data required; personal data never appears in list projections, comments or ratings.

## 5. Git and review

- Branch per feature (`feat/FEAT-005-listing-authoring`), conventional commits
  (`feat(selling): add listing publication`), one feature per pull request.
- A feature PR must reference its `FEAT-` id and list verified acceptance IDs.
- No direct commits to `main`; no merge without an independent reviewer report.

## 6. Definition of done (per feature)

1. All acceptance criteria have automated tests that pass.
2. All `checks[].argv` from the plan pass in the approved environment.
3. Static analysis and coverage gates pass.
4. No blocker or major findings from the reviewer.
5. No change to approved specification or plan files.
6. Migration applied from an empty database in a test; no destructive SQL.
7. User-facing text is clear, English, and labels simulated money as simulated.
8. Backend and frontend dependency vulnerability checks pass (NFR-014).
9. Every UI change has light/dark and accessibility evidence from the UX review.
