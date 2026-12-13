# FEAT-010 — Moderation: reports, takedown, suspension and audit

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-004 answered 2026-12-11: post-moderation with hide/restore and user
  suspension; Q-022 answered 2026-12-13: ban = indefinite reversible suspension)
- Business owner / source references: SRC-1 "RBAC with roles - Admin, moderator, user"; SRC-2
  moderation and reports; Q-032
- Depends on (FEAT IDs): FEAT-004, FEAT-005, FEAT-002, FEAT-006, FEAT-007, FEAT-008
- Requirement / RULE / NFR IDs: FR-1001…FR-1009, RULE-1001…RULE-1007, RULE-404, NFR-001, NFR-008, DB-019…DB-021

## 1. Business objective and boundaries (BA)
The marketplace must be able to remove abusive or prohibited content quickly, stop a bad actor, and prove
afterwards who did what and why. Moderators need a queue and a small set of decisive actions.

Actors: reporter (any authenticated user), moderator, admin (can also moderate), seller (subject), system
(audit).
In scope: report a listing, moderation queue, resolve report, hide/restore listing, suspend/unsuspend user,
moderation action history, immutable audit, conflict-of-interest checks, cascade of suspension.
Exclusions: pre-publication review queue (Q-004), automated content scanning, appeals workflow, fines,
law-enforcement export, message moderation and any admin message read (RULE-905).

## 2. Functional requirements and workflows (BA)
- **FR-1001** An authenticated user reports an active listing with a reason code and optional details.
- **FR-1002** A moderator lists open reports ordered oldest first, paginated.
- **FR-1003** A moderator hides a listing with a reason; it becomes `SUSPENDED` and leaves the catalog.
- **FR-1004** A moderator restores a suspended listing; it becomes `ACTIVE` if still valid, otherwise
  `EXPIRED`.
- **FR-1005** A moderator suspends a user with a reason; the user's sessions are revoked, listings hidden
  and open auctions cancelled. Self-suspension and suspending an `ADMIN` are forbidden; only an `ADMIN`
  may suspend a `MODERATOR` (RULE-1003).
- **FR-1006** A moderator unsuspends a user; the account is `ACTIVE` but must log in again.
- **FR-1008** The listing detail exposes a report form for authenticated non-owners with a reason-code
  selector, optional details and a confirmation; success shows the report status.
- **FR-1009** A moderator lists moderation actions with actor, target, action, reason and timestamp,
  paginated and filterable by target; the query never exposes personal data beyond display names.
- **FR-1007** Every action is recorded immutably with actor, target, reason and correlation id; reports are
  resolved as `ACTIONED` or `DISMISSED`.

Flows: report → queue → inspect → hide listing and/or suspend seller → resolve report as ACTIONED.
Failure: non-moderator → `403`; own listing/report → `403 MARKETPLACE_SELF_MODERATION`; suspend admin →
`403 MARKETPLACE_FORBIDDEN_TARGET`; duplicate report → `409`.

## 3. Business rules and edge cases (BA)
RULE-1001 (reporting), RULE-1002 (takedown), RULE-1003 (suspension), RULE-1004 (immutable audit),
RULE-1005 (resolution), RULE-1006 (conflict of interest), RULE-1007 (restore), RULE-404 (suspension
effect).

Edge cases: hiding a listing with an open auction cancels the auction without a winner; hiding a `SOLD`
listing leaves the order untouched and only blocks further trade; restoring a listing whose auction window
passed yields `EXPIRED`; a suspended user's paid orders stay visible to the buyer and admin; two moderators
acting on the same report: the second gets `409` because the report is already resolved; suspending a user
who is the last admin is refused by RULE-402 through the role check.

## 4. Acceptance criteria (BA)
- **AC-110** An authenticated user reporting an active listing receives `201` with status `OPEN`; a second
  report by the same user for the same listing returns `409 MARKETPLACE_DUPLICATE_REPORT`.
- **AC-111** Reporting one's own listing returns `403 MARKETPLACE_SELF_MODERATION`, and no report is created.
- **AC-112** A moderator hiding a listing sets it `SUSPENDED` with the reason code, removes it from catalog
  results, and a bid or buy-now on it returns `404` without creating an order; a suspended seller's
  listings never expose contact details even when the seller enabled contact sharing.
- **AC-113** A `USER` or `SELLER` calling any moderation endpoint receives `403 MARKETPLACE_FORBIDDEN`, and
  a moderator acting on their own listing receives `403 MARKETPLACE_SELF_MODERATION`.
- **AC-114** Suspending a user revokes their refresh tokens, returns `403 MARKETPLACE_ACCOUNT_SUSPENDED` on
  their next request, hides their `ACTIVE` listings, and cancels their open auctions without a winner.
- **AC-115** Every hide, restore, suspend, unsuspend and resolution writes exactly one `moderation_action`
  row and one `audit_log` row; resolution uses `targetType=REPORT` and `action=RESOLVE_REPORT`; a direct
  attempt to update or delete either row fails at the database.
- **AC-116** Restoring a suspended listing returns it to `ACTIVE` when its auction window is still open and
  to `EXPIRED` otherwise; unsuspending a user restores `ACTIVE` status while their old sessions stay revoked.
- **AC-204** A moderator suspending an `ADMIN`, or another `MODERATOR`, receives
  `403 MARKETPLACE_FORBIDDEN_TARGET` and no moderation or audit row is written; only an `ADMIN` may suspend
  a `MODERATOR` (RULE-1003).
- **AC-221** A moderator suspending their own account receives `403 MARKETPLACE_FORBIDDEN_TARGET`; no
  moderation or audit row is written and the account stays `ACTIVE` (RULE-1003).
- **AC-222** A moderator resolving a report they filed, or moderating their own listing or comment,
  receives `403 MARKETPLACE_SELF_MODERATION`; no state change, moderation action or audit row is written,
  and another moderator may act (RULE-1006).

- **AC-117** The moderation queue, report detail and action history render at 1280x800 and 360x800 with status, reason and target information; hide, restore, suspend and unsuspend actions use a confirmation dialog that names the target and consequence; tables collapse to cards on mobile; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-118** A 403 MARKETPLACE_FORBIDDEN, MARKETPLACE_SELF_MODERATION or MARKETPLACE_FORBIDDEN_TARGET, or a 409 duplicate/resolved response, shows the mapped safe message, keeps the current queue state, prevents duplicate submission and moves focus to the alert; a successful action removes the item from the open queue and announces the new state.
- **AC-163** A moderator lists open reports oldest-first with pagination and resolves each report to
  `ACTIONED` or `DISMISSED`; resolving an already-resolved report returns `409`; every resolution writes
  one `moderation_action` with `targetType=REPORT` and `action=RESOLVE_REPORT`, plus one `audit_log` row.
- **AC-189** An authenticated non-owner opens the report form from listing detail, selects a reason code,
  submits, and sees the `OPEN` status; the form is keyboard operable, shows field errors, and is absent for
  anonymous users and the listing owner (FR-1008).
- **AC-190** A moderator lists moderation actions newest-first with pagination and filters by target;
  a non-moderator receives `403 MARKETPLACE_FORBIDDEN`; the response contains no email, phone or message body
  (FR-1009).

## 5. Architecture and interface contracts (Architect)
Components: `trust.api` (`ReportController`, `ModerationController`), `trust.application` (`ReportListing`,
`ResolveReport`, `HideListing`, `RestoreListing`, `SuspendUser`, `UnsuspendUser`, `ListModerationActions`),
`trust.domain` (`Report`, `ModerationAction`, `ReasonCode`), `trust.infrastructure` (repositories, audit
writer). Contracts: `contracts/api-v1.md` §11. Trust boundary: moderator capability plus conflict-of-interest
check; audit is append-only. Failure behaviour: moderation action, listing/user state change and audit row
are one transaction. ADR-009.

## 6. Persistence and migration (Database Expert)
`V009__moderation.sql`: `report` (DB-019, partial unique open report), `moderation_action` (DB-020,
append-only triggers, target types including `REPORT`, actions including `RESOLVE_REPORT`), plus audit
indexes. Cascading suspension updates listings and auctions in the same
transaction. No backfill. Retention 24 months (RULE-1204; Q-005 answered 2026-12-11).

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/trust/**`,
`backend/src/main/resources/db/migration/V009__moderation.sql`,
`frontend/src/features/moderation/{ReportQueuePage.tsx,ModerationActionDialog.tsx,ModerationHistory.tsx}`.
Steps: report aggregate with duplicate rule; queue query; hide/restore with listing state guard; suspend
with session revocation and cascade; audit writer; resolution states; controllers; frontend queue with
reason-code selector and confirmation; tests tagged `feature-010`.
Discretion: reason-code labels, notes length. Resolved reports cannot be reopened (RULE-1005); there is no
admin reopen path.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1001 | AC-110 | report twice | 201 then 409 |
| TEST-1002 | AC-111 | report own listing | 403, no row |
| TEST-1003 | AC-112 | hide then bid/buy; suspend sharing seller | SUSPENDED, hidden, 404, no order; no contact |
| TEST-1004 | AC-113 | non-moderator, self-moderation | 403 both |
| TEST-1005 | AC-114 | suspend user | sessions revoked, listings hidden, auctions cancelled |
| TEST-1006 | AC-115 | act then update/delete audit | one row each, DB rejects mutation |
| TEST-1007 | AC-116 | restore listing/user | ACTIVE or EXPIRED; sessions still revoked |
| TEST-1008 | AC-117 | moderation queue at 1280x800 and 360x800 | oldest-first, cards, actions, axe clean |
| TEST-1009 | AC-118 | 403/404/409/429/5xx actions | mapped alerts, state preserved, no duplicate action |
| TEST-1010 | AC-163 | queue order/page and resolution outcomes | oldest-first; ACTIONED/DISMISSED; 409; audit rows |
| TEST-1011 | AC-189 | report form as non-owner, owner, anonymous | submit + OPEN status; absent for owner/anonymous; axe clean |
| TEST-1012 | AC-190 | moderation history as moderator/non-moderator | newest-first, filters, 403, no PII |
| TEST-1013 | AC-204 | moderator suspends ADMIN/MODERATOR; ADMIN suspends MODERATOR | 403 / 200; no row on 403 |
| TEST-1014 | AC-221 | moderator suspends own account | 403 FORBIDDEN_TARGET; no row; account ACTIVE |
| TEST-1015 | AC-222 | moderator resolves own report; moderates own listing/comment | 403 SELF_MODERATION; no rows; another moderator succeeds |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-010`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/moderation`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-110…AC-118, AC-163, AC-189, AC-190, AC-204, AC-221 and AC-222 verified; checks pass; no blocker/major
findings; audit immutability and report-resolution action proven by test; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-004 answered 2026-12-11**: post-moderation — listings publish immediately and moderators act on
reports. AC-110…AC-116 stand; no `PENDING_REVIEW` state and no review queue are needed in baseline-4.
Assumption A-12 confirmed. **Q-022 answered 2026-12-13**: a ban is an indefinite suspension,
reversible by a moderator or admin; sessions are revoked, listings hidden and open auctions cancelled;
no timed expiry or strike system in baseline-4. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-117, AC-118, AC-189, AC-190.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/listings/:id/report`, `/moderation`, `/moderation/reports/:id`,
  `/moderation/actions`.
- **Layout and copy:** queue table oldest first with report id, listing title, reason, reporter display name, age and status; detail with listing summary, reason code label, details, actions "Hide listing", "Restore listing", "Suspend user", "Unsuspend user", "Dismiss report", "Resolve as actioned"; confirmation copy names the target and consequence.
- **Components and tokens:** `DataTable`, `Pagination`, `Badge`, `StatusBadge`, `Dialog`, `ConfirmDialog`, `Button`, `Alert`, `EmptyState`, `Skeleton`.
- **Forms and validation:** reason code required select with plain-language labels; notes optional; resolution requires an outcome; no free-text target ids.
- **State matrix:** loading; empty queue; populated; resolved; 403 no-access; 409 duplicate/already resolved; self-moderation; forbidden target; 429; 5xx; success.
- **Accessibility and responsive:** table caption/headers, row action names include the target, dialog focus trap and restore, cards at 360 px, axe clean.
- **Browser scenarios and evidence:** moderator opens queue; hides a listing with confirmation; tries to moderate own listing; resolves a report; non-moderator sees no-access. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-117, AC-118, AC-189, AC-190.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-117, AC-118, AC-189 and AC-190.
- Any candidate change invalidates all previous reviews.
