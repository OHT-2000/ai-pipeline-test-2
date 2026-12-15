# FEAT-004 — RBAC, roles and user administration

- Baseline / revision: `marketplace-v2-baseline-4` / r6
- Specification status: **ready** (content complete including v2 UX; Q-020 answered 2026-12-13: registration grants `SELLER`; r6 amendment approved 2026-12-15 moves DB-007 `category` to FEAT-004/V003)
- Business owner / source references: SRC-1 "RBAC with roles - Admin, moderator, user each user can be
  both the buyer and a seller"; Q-032 (category administration and `/admin` overview ownership)
- Depends on (FEAT IDs): FEAT-003, FEAT-002
- Requirement / RULE / NFR IDs: FR-401…FR-409, RULE-401…RULE-405, NFR-001, NFR-008, DB-002, DB-021, DB-007

## 1. Business objective and boundaries (BA)
The marketplace needs privileged capabilities without giving every user administrative power. Every
account is a user (buyer and seller at once); moderators can act on abuse; admins manage roles, categories
and banners. This feature delivers the role model and its administration so later features can protect
their endpoints with a single mechanism.

Actors: user (holds `USER`), seller (`USER` + `SELLER`, granted at registration), moderator
(`USER` + `MODERATOR`), admin (`USER` + `ADMIN`).
In scope: role model, effective-role resolution, grant/revoke endpoints for `MODERATOR`/`ADMIN`,
last-admin protection, self-change protection, audit of role changes, user administration listing.
Exclusions: per-object permissions, delegated administration, custom roles, organisation accounts,
suspension (FEAT-010), granting/revoking `SELLER` (registration-managed).

## 2. Functional requirements and workflows (BA)
- **FR-401** Every authenticated account implicitly holds `USER`; `SELLER` is granted at registration;
  `MODERATOR` and `ADMIN` are additive and admin-managed.
- **FR-402** An admin lists users with search by email/display name, filter by role and status, paginated.
- **FR-403** An admin grants `MODERATOR` or `ADMIN` to a user; the grant is idempotent.
- **FR-404** An admin revokes `MODERATOR` or `ADMIN`; revoking the last active `ADMIN` is rejected.
- **FR-405** No user may grant or revoke a role on themselves.
- **FR-406** Every grant/revoke writes an immutable audit entry with actor, target, role and correlation id.
- **FR-407** Granting or revoking `USER` or `SELLER` through the admin API is rejected with `400`.
- **FR-408** An admin lists, creates, renames, reorders, activates/deactivates and deletes categories through
  `/api/v1/admin/categories`; a category with listings cannot be deleted (`409`).
- **FR-409** The `/admin` overview is an ADMIN-only landing page linking to users, categories, banners,
  metrics, audit and privacy surfaces; it renders no personal data.

Normal flow: admin opens user list → selects user → grants moderator → target gains moderator endpoints
without re-login. Failure flow: last admin demotion → `409 MARKETPLACE_LAST_ADMIN`; non-admin call →
`403 MARKETPLACE_FORBIDDEN`; self-change → `403 MARKETPLACE_SELF_ROLE_CHANGE`; category delete with listings
→ `409 MARKETPLACE_CATEGORY_IN_USE`.

## 3. Business rules and edge cases (BA)
RULE-401 (role model, 60 s cache), RULE-402 (administration and last-admin), RULE-403 (capability and
ownership), RULE-404 (suspension effect, owned by FEAT-010), RULE-405 (audit). Edge cases: granting an
already-held role returns 200 without a second audit row; revoking a role the user does not hold returns
200 (idempotent); a suspended user can still receive roles but cannot use them; erasure or anonymization of
the last active admin is rejected by FEAT-013 AC-228, while role revocation remains governed by AC-034.

## 4. Acceptance criteria (BA)
- **AC-030** A newly registered user has roles `["USER","SELLER"]` and receives `403
  MARKETPLACE_FORBIDDEN` from `GET /api/v1/admin/users`.
- **AC-031** After an admin grants `MODERATOR`, the target user's effective roles include `MODERATOR` and a
  local authorization probe protected by `hasRole('MODERATOR')` succeeds without re-login (within the 60 s
  role cache window or immediately after cache invalidation). The probe is test-only; FEAT-010 owns the
  real moderator endpoints.
- **AC-032** A `MODERATOR` attempting to grant a role receives `403 MARKETPLACE_FORBIDDEN`, and no role row
  or audit entry is written.
- **AC-033** An admin attempting to revoke their own `ADMIN` role receives `403 MARKETPLACE_SELF_ROLE_CHANGE`
  and keeps the role.
- **AC-034** Revoking the only remaining `ADMIN` role returns `409 MARKETPLACE_LAST_ADMIN` and leaves the
  role intact.
- **AC-035** Each successful grant and revoke produces exactly one `audit_log` row with actor, target and
  role, and audit rows cannot be modified or deleted through the API.

- **AC-038** The admin user list and role editor render at 1280x800 and 360x800 with search, role/status filters, pagination, role badges with text, and a table that collapses to cards on mobile; the role editor is keyboard operable and axe reports no serious or critical violations; a non-admin sees the no-access page and no user data.
- **AC-039** When a grant or revoke returns 403, 404 or 409 MARKETPLACE_LAST_ADMIN, the role editor shows the mapped safe message, keeps the current role state, prevents duplicate submission and moves focus to the alert; a successful grant or revoke shows the new role and announces it politely.
- **AC-173** An admin lists, creates, renames, reorders and deactivates categories; creating a duplicate slug
  returns `409 MARKETPLACE_CATEGORY_EXISTS`; deleting a category with listings returns `409
  MARKETPLACE_CATEGORY_IN_USE`; a successful delete returns `204` (FR-408).
- **AC-174** A non-admin calling any `/api/v1/admin/categories` endpoint receives `403
  MARKETPLACE_FORBIDDEN`; an invalid category payload returns `400 MARKETPLACE_VALIDATION_FAILED` and
  writes nothing (FR-408).
- **AC-175** The `/admin` overview and `/admin/categories` screens render at 1280x800 and 360x800 with
  links to users, categories, banners, metrics, audit and privacy, a category table/editor, active toggles,
  no horizontal overflow, and axe reporting no serious or critical violations; a non-admin sees the
  no-access page (FR-409).
- **AC-176** Granting or revoking `USER` or `SELLER` through the admin role API returns `400
  MARKETPLACE_INVALID_ROLE` and writes no role or audit row (FR-407).
- **AC-207** An admin attempting to grant themselves `MODERATOR` or `ADMIN` receives `403
  MARKETPLACE_SELF_ROLE_CHANGE`; no role row or audit row is written (FR-405, RULE-402).
- **AC-208** The admin user list API filters by email/display-name search, role and status with
  pagination; an unknown role or status filter returns `400 MARKETPLACE_INVALID_FILTER` and a non-admin
  receives `403 MARKETPLACE_FORBIDDEN` (FR-402).

## 5. Architecture and interface contracts (Architect)
Components: `access.api` (`AdminUserController`, `AdminCategoryController`), `access.application`
(`GrantRole`, `RevokeRole`, `ListUsers`, `ManageCategory`), `access.domain` (`Role`, `RoleGrant`,
`LastAdminRule`, `Category`), `access.infrastructure` (role repository, role cache with invalidation on
write, category repository), `platform.security` (`@PreAuthorize` helpers, `CurrentActor`). The `/admin`
overview read model is served by `AdminOverviewController` and links to the owned admin surfaces.
Contracts: `contracts/api-v1.md` §4. Trust boundary: role checks are server-side only;
role claims in the JWT are informational. ADR-004 (roles resolved per request).

## 6. Persistence and migration (Database Expert)
`V003__access_control.sql`: `category` (DB-007) and access-control indexes on `user_role` (DB-002),
including the role lookup and `granted_by` indexes. FEAT-005 owns the category seed in its V004 migration;
the table is created here so category administration and the listing foreign key have one owner. The
`user_role` table itself is created in V002 so FEAT-003 can grant `SELLER` at registration with
`granted_by = NULL`. Audit rows use `audit_log` (DB-021) from FEAT-001. No role backfill; the first admin
is created by an environment-seeded bootstrap command documented in the runbook (not a migration).

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/access/**`,
`backend/src/main/resources/db/migration/V003__access_control.sql`,
`frontend/src/features/admin-users/{UserListPage.tsx,RoleEditor.tsx}`,
`frontend/src/features/admin-categories/{CategoryListPage.tsx,CategoryEditor.tsx}`,
`frontend/src/features/admin-overview/AdminOverviewPage.tsx`,
`frontend/src/features/moderation/` (route guard only).
Steps: role enum and grant aggregate; repository; role resolution service with cache; grant/revoke use
cases with last-admin and self-change guards; audit writer; admin controller; frontend list and role
editor; tests tagged `feature-004`.
Discretion: cache implementation (Caffeine vs. simple map), bootstrap admin mechanism.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-401 | AC-030 | new user calls admin endpoint | roles USER+SELLER; 403 |
| TEST-402 | AC-031 | grant then call local test-only moderator probe | 200 |
| TEST-403 | AC-032 | moderator grants role | 403, no rows |
| TEST-404 | AC-033 | admin revokes own admin | 403, role kept |
| TEST-405 | AC-034 | revoke last admin | 409, role kept |
| TEST-406 | AC-035 | grant/revoke then query audit | one row each, immutable |
| TEST-407 | AC-038 | admin user list and role editor at 1280x800 and 360x800 | filters, badges, cards, keyboard, axe clean |
| TEST-408 | AC-039 | 403/404/409 role-editor failures | mapped alert, state preserved, focus alert, no duplicate submit |
| TEST-409 | AC-173 | category CRUD and delete-in-use | 201/200/204; duplicate 409; in-use 409 |
| TEST-410 | AC-174 | non-admin and invalid category requests | 403 / 400; no write |
| TEST-411 | AC-175 | admin overview and category UI at 1280x800 and 360x800 | links, table/editor, axe clean, no overflow |
| TEST-412 | AC-176 | grant/revoke USER or SELLER | 400 MARKETPLACE_INVALID_ROLE; no audit row |
| TEST-413 | AC-207 | admin grants self MODERATOR/ADMIN | 403 MARKETPLACE_SELF_ROLE_CHANGE; no role or audit row |
| TEST-414 | AC-208 | search/filter/paginate users; invalid filter; non-admin | filtered pages; 400; 403 |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-004`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/admin-users src/features/admin-categories src/features/admin-overview`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-030…AC-035, AC-038/AC-039, AC-173…AC-176, AC-207 and AC-208 verified; checks pass; no blocker/major findings;
bootstrap admin documented; category and overview UI implemented in this feature; no spec/plan edits.

## 10. Open questions and review status (PM)
No blocking question. Q-007 is answered (email + password only), so FEAT-003 is ready; FEAT-004 executes
after it in plan order (priority 3 → 4). Role administration needs no change from the Q-006 decision.
Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-038, AC-039, AC-175.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/admin` overview, `/admin/users` with a user table and role editor dialog/drawer,
  `/admin/categories` with a category table/editor.
- **Layout and copy:** dense table at desktop, cards at mobile; columns Email, Display name, Roles, Status, Last login, Actions. Role badges include `USER`, `SELLER`, `MODERATOR`, `ADMIN`; `USER` and `SELLER` are shown as non-editable. Role editor title "Edit roles for {display name}"; buttons "Grant moderator", "Grant admin", "Revoke moderator", "Revoke admin"; last-admin copy "The last admin cannot be removed."
- **Components and tokens:** `DataTable`, `Pagination`, `RoleBadge`, `StatusBadge`, `Dialog`, `Button`, `Alert`, `EmptyState`, `Skeleton`.
- **Forms and validation:** search debounced; role change is a single action with confirmation for revoke; no free-text roles; server remains the authority.
- **State matrix:** loading table; empty search result; populated; grant/revoke success; 403 no-access; 404 target; 409 last admin; 429; 5xx; self-change disabled with explanation.
- **Accessibility and responsive:** table caption and `th scope`; row actions have accessible names; focus returns to the row after dialog close; cards at 360 px; axe clean.
- **Browser scenarios and evidence:** admin views users; grants moderator; tries to revoke the last admin; non-admin sees no-access. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-038, AC-039, AC-175.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-038, AC-039 and AC-175.
- Any candidate change invalidates all previous reviews.
