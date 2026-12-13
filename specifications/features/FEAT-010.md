# FEAT-010 — Moderation: reports, takedown, suspension and audit

- Baseline / revision: `marketplace-v2-baseline-2` / r2
- Specification status: **ready** (Q-004 answered 2026-12-11: post-moderation with hide/restore and user
  suspension; Q-022 answered 2026-12-13: ban = indefinite reversible suspension)
- Business owner / source references: SRC-1 "RBAC with roles - Admin, moderator, user"
- Depends on (FEAT IDs): FEAT-004, FEAT-005, FEAT-002
- Requirement / RULE / NFR IDs: FR-1001…FR-1007, RULE-1001…RULE-1007, RULE-404, NFR-001, NFR-008, DB-019…DB-021

## 1. Business objective and boundaries (BA)
The marketplace must be able to remove abusive or prohibited content quickly, stop a bad actor, and prove
afterwards who did what and why. Moderators need a queue and a small set of decisive actions.

Actors: reporter (any authenticated user), moderator, admin (can also moderate), seller (subject), system
(audit).
In scope: report a listing, moderation queue, resolve report, hide/restore listing, suspend/unsuspend user,
moderation action history, immutable audit, conflict-of-interest checks, cascade of suspension.
Exclusions: pre-publication review queue (Q-004), automated content scanning, appeals workflow, fines,
law-enforcement export, message moderation (only report-driven admin read).

## 2. Functional requirements and workflows (BA)
- **FR-1001** An authenticated user reports an active listing with a reason code and optional details.
- **FR-1002** A moderator lists open reports ordered oldest first, paginated.
- **FR-1003** A moderator hides a listing with a reason; it becomes `SUSPENDED` and leaves the catalog.
- **FR-1004** A moderator restores a suspended listing; it becomes `ACTIVE` if still valid, otherwise
  `EXPIRED`.
- **FR-1005** A moderator suspends a user with a reason; the user's sessions are revoked, listings hidden
  and open auctions cancelled.
- **FR-1006** A moderator unsuspends a user; the account is `ACTIVE` but must log in again.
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
  results, and a bid or buy-now on it returns `404` or `409` without creating an order.
- **AC-113** A non-moderator calling any moderation endpoint receives `403 MARKETPLACE_FORBIDDEN`, and a
  moderator acting on their own listing receives `403 MARKETPLACE_SELF_MODERATION`.
- **AC-114** Suspending a user revokes their refresh tokens, returns `403 MARKETPLACE_ACCOUNT_SUSPENDED` on
  their next request, hides their `ACTIVE` listings, and cancels their open auctions without a winner.
- **AC-115** Every hide, restore, suspend, unsuspend and resolution writes exactly one `moderation_action`
  row and one `audit_log` row, and a direct attempt to update or delete either row fails at the database.
- **AC-116** Restoring a suspended listing returns it to `ACTIVE` when its auction window is still open and
  to `EXPIRED` otherwise; unsuspending a user restores `ACTIVE` status while their old sessions stay revoked.

- **AC-117** The moderation queue, report detail and action history render at 1280x800 and 360x800 with status, reason and target information; hide, restore, suspend and unsuspend actions use a confirmation dialog that names the target and consequence; tables collapse to cards on mobile; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-118** A 403 MARKETPLACE_FORBIDDEN, MARKETPLACE_SELF_MODERATION or MARKETPLACE_FORBIDDEN_TARGET, or a 409 duplicate/resolved response, shows the mapped safe message, keeps the current queue state, prevents duplicate submission and moves focus to the alert; a successful action removes the item from the open queue and announces the new state.

## 5. Architecture and interface contracts (Architect)
Components: `trust.api` (`ReportController`, `ModerationController`), `trust.application` (`ReportListing`,
`ResolveReport`, `HideListing`, `RestoreListing`, `SuspendUser`, `UnsuspendUser`, `ListModerationActions`),
`trust.domain` (`Report`, `ModerationAction`, `ReasonCode`), `trust.infrastructure` (repositories, audit
writer). Contracts: `contracts/api-v1.md` §11. Trust boundary: moderator capability plus conflict-of-interest
check; audit is append-only. Failure behaviour: moderation action, listing/user state change and audit row
are one transaction. ADR-009.

## 6. Persistence and migration (Database Expert)
`V009__moderation.sql`: `report` (DB-019, partial unique open report), `moderation_action` (DB-020,
append-only triggers), plus audit indexes. Cascading suspension updates listings and auctions in the same
transaction. No backfill. Retention 24 months (RULE-1204, pending Q-005).

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/trust/**`,
`backend/src/main/resources/db/migration/V009__moderation.sql`,
`frontend/src/features/moderation/{ReportQueuePage.tsx,ModerationActionDialog.tsx,ModerationHistory.tsx}`.
Steps: report aggregate with duplicate rule; queue query; hide/restore with listing state guard; suspend
with session revocation and cascade; audit writer; resolution states; controllers; frontend queue with
reason-code selector and confirmation; tests tagged `feature-010`.
Discretion: reason-code labels, notes length, whether admins can reopen a dismissed report (proposed: no).

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1001 | AC-110 | report twice | 201 then 409 |
| TEST-1002 | AC-111 | report own listing | 403, no row |
| TEST-1003 | AC-112 | hide then bid/buy | SUSPENDED, hidden, no order |
| TEST-1004 | AC-113 | non-moderator, self-moderation | 403 both |
| TEST-1005 | AC-114 | suspend user | sessions revoked, listings hidden, auctions cancelled |
| TEST-1006 | AC-115 | act then update/delete audit | one row each, DB rejects mutation |
| TEST-1007 | AC-116 | restore listing/user | ACTIVE or EXPIRED; sessions still revoked |
Checks: `backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-010`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/moderation`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-110…AC-118 verified; checks pass; no blocker/major findings; audit immutability proven by test; no
spec/plan edits.

## 10. Open questions and review status (PM)
**Q-004 answered 2026-12-11**: post-moderation — listings publish immediately and moderators act on
reports. AC-110…AC-116 stand; no `PENDING_REVIEW` state and no review queue are needed in baseline 1.
Assumption A-12 confirmed. **Q-022 answered 2026-12-13**: a ban is an indefinite suspension,
reversible by a moderator or admin; sessions are revoked, listings hidden and open auctions cancelled;
no timed expiry or strike system in baseline 1. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-117, AC-118.
- **Screens/routes:** `/moderation`, `/moderation/reports/:id`, `/moderation/actions`.
- **Layout and copy:** queue table oldest first with report id, listing title, reason, reporter display name, age and status; detail with listing summary, reason code label, details, actions "Hide listing", "Restore listing", "Suspend user", "Unsuspend user", "Dismiss report", "Resolve as actioned"; confirmation copy names the target and consequence.
- **Components and tokens:** `DataTable`, `Pagination`, `Badge`, `StatusBadge`, `Dialog`, `ConfirmDialog`, `Button`, `Alert`, `EmptyState`, `Skeleton`.
- **Forms and validation:** reason code required select with plain-language labels; notes optional; resolution requires an outcome; no free-text target ids.
- **State matrix:** loading; empty queue; populated; resolved; 403 no-access; 409 duplicate/already resolved; self-moderation; forbidden target; 429; 5xx; success.
- **Accessibility and responsive:** table caption/headers, row action names include the target, dialog focus trap and restore, cards at 360 px, axe clean.
- **Browser scenarios and evidence:** moderator opens queue; hides a listing with confirmation; tries to moderate own listing; resolves a report; non-moderator sees no-access. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-117, AC-118.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-117 and AC-118.
- Any candidate change invalidates all previous reviews.
