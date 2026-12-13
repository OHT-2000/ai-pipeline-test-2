# FEAT-013 — GDPR privacy lifecycle: consent, export, erasure and retention

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-005 answered 2026-12-11: 30-day grace, anonymization, 6-year
  pseudonymized financial records, 90-day logs, 24-month audit)
- Business owner / source references: SRC-1 "personal data security in accordance of EU GDPR guidelines";
  SRC-2 privacy lifecycle; Q-005, Q-026, Q-030, Q-032
- Depends on (FEAT IDs): FEAT-003, FEAT-008, FEAT-002, FEAT-014, FEAT-009, FEAT-005, FEAT-007, FEAT-010, FEAT-012
- Requirement / RULE / NFR IDs: FR-1301…FR-1312, RULE-1301…RULE-1308, NFR-001, ADR-002, DB-001, DB-004,
  DB-025, DB-028, DB-029

## 1. Business objective and boundaries (BA)
Users must be able to see and control their personal data: know what they consented to, download a copy,
and have their account erased while the platform keeps only what it must keep for legal and financial
records.

Actors: user (consent, export, erasure, cancellation), admin (audited visibility of privacy requests),
system (export job, grace expiry, anonymization, retention).
In scope: consent capture and withdrawal, self-service export with time-limited download, erasure request
with 30-day grace and cancellation, anonymization job, deferral when obligations exist, retention job for
operational data, audit evidence of every request.
Exclusions: legal hold workflow, DPO console, breach notification tooling, consent for cookies beyond the
session cookie, data-processing agreements, cross-border transfer records, backups beyond documented
retention.

## 2. Functional requirements and workflows (BA)
- **FR-1301** Registration records terms and privacy consent with document versions; marketing consent is
  optional and separately recorded.
- **FR-1302** A user withdraws marketing consent at any time; withdrawal is immediate and does not affect
  account use.
- **FR-1303** A user requests a data export; the platform produces a ZIP archive containing `data.json`
  with the user's profile, consent records, listings, orders, bids, ratings, comments, inquiry messages,
  reports and audit entries about the user, plus a download link valid for 24 hours.
- **FR-1304** A user requests erasure; the account enters a 30-day grace period and all refresh tokens are
  revoked.
- **FR-1305** A user cancels erasure during the grace period; the account returns to `ACTIVE`.
- **FR-1306** After the grace period the anonymization job removes personal data, archives listings, deletes
  images, pseudonymizes references and sets status `DELETED`.
- **FR-1307** If the user has open obligations (paid orders or open auctions), anonymization is deferred
  with a reason and completes when obligations resolve or after the maximum deferral; unpaid orders are
  cancelled first.
- **FR-1308** A retention job deletes expired tokens, old login attempts, old idempotency keys and expired
  metrics according to configuration.
- **FR-1309** Every privacy request and completion is recorded in `privacy_request` and `audit_log`.
- **FR-1310** An admin can list privacy requests without seeing export contents.
- **FR-1311** The export includes the user's comments and ratings; anonymization soft-deletes comments and
  keeps ratings with the pseudonymous user id so aggregates stay correct, never exposing the erased
  identity.
- **FR-1312** An admin updates the recorded status of a privacy request; every change is audited and never
  exposes export contents.

Flows: consent → export → erasure request → grace → anonymize. Failure: second export within 24 h → `429`;
erasure while `PENDING_DELETION` → `409`; cancel without a request → `404`; download by another user →
`404`; download after expiry → `410`.

## 3. Business rules and edge cases (BA)
RULE-1301 (consent), RULE-1302 (export), RULE-1303 (erasure/anonymization), RULE-1304 (deferral),
RULE-1305 (access control on personal data), RULE-1306 (minimization), RULE-1307 (evidence), RULE-1308
(transport/secrets).

Edge cases: an account with a `PAID` order is anonymized only after completion or the 90-day cap; an
anonymized seller's completed orders remain readable by the buyer with "Deleted user" as counterparty; an
erased user's email placeholder cannot be registered again by another person (hash-based, non-routable); the
export must include consent history and audit entries about the user but never other users' data; the
anonymization job is idempotent and resumable; deletion of images is asynchronous but retried until done;
cancelling erasure after grace started is refused.

## 4. Acceptance criteria (BA)
- **AC-140** An export request returns `202` and produces a downloadable JSON archive containing the user's
  profile (including the contact-sharing setting), consents (including `CONTACT_SHARING`), listings, bids,
  orders, inquiries, comments, ratings and own reports, and no other user's personal data.
- **AC-141** A second export request within 24 hours returns `429 MARKETPLACE_EXPORT_THROTTLED`; a download
  by a different user returns `404`, and an expired link returns `410`.
- **AC-142** An erasure request sets status `PENDING_DELETION` with `graceEndsAt` 30 days later, revokes all
  refresh tokens, and blocks normal API use with `403 MARKETPLACE_ACCOUNT_PENDING_DELETION` while still
  allowing the cancellation call.
- **AC-143** Cancelling erasure during the grace period returns the account to `ACTIVE`; the user must log in
  again because previous sessions stay revoked.
- **AC-144** After the grace period the anonymization job replaces the email with a non-routable placeholder,
  replaces display name with `Deleted user`, clears phone, city and password hash, sets status `DELETED`
  and `anonymizedAt`, archives the user's listings and deletes their images, while orders, payments and
  ledger rows remain with the pseudonymous user id.
- **AC-145** When the user has a `PAID` order, erasure is recorded as `DEFERRED` with a reason, no personal
  data is removed before the order completes, and anonymization completes afterwards or at the 90-day cap.
- **AC-146** Registration stores `TERMS` and `PRIVACY` consent with document versions and timestamps; a
  marketing withdrawal sets `revokedAt` immediately without blocking account use; enabling or disabling
  contact sharing stores a `CONTACT_SHARING` consent event and an audit entry; registration without terms
  or privacy acceptance returns `400 MARKETPLACE_CONSENT_REQUIRED`.
- **AC-147** The retention job deletes refresh tokens expired for more than 30 days, login attempts older
  than 90 days, idempotency keys older than 24 hours and metrics older than the configured retention, and
  records the run; running it twice deletes nothing the second time.
- **AC-139** Anonymization soft-deletes the user's comments so they disappear from public lists, keeps their
  ratings under the pseudonymous user id, and the export includes both; no public response reveals the
  erased identity.

- **AC-148** The privacy overview renders at 1280x800 and 360x800 with consent history, export request status, erasure status and a danger-zone action; the erasure confirmation dialog explains the 30-day grace and consequence; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-149** A 429 export throttle, 409 erasure conflict or 410 expired download shows the mapped safe message and keeps the current status; destructive erasure requires explicit confirmation, initial focus is on Cancel, and a successful request shows the new status and announces it politely.
- **AC-193** A `PENDING_DELETION` user can log in only for the cancellation flow: the restricted token
  permits `POST /api/v1/me/privacy/erasure/cancel` and logout, and every other endpoint returns `403
  MARKETPLACE_ACCOUNT_PENDING_DELETION`; after cancellation the user must log in again (Q-026).
- **AC-194** Anonymization soft-deletes inquiry messages authored by the erased user without mutating the
  stored body; message content is no longer returned, while thread metadata and the counterparty's messages
  remain (Q-030).
- **AC-195** An admin opens `/admin/privacy`, lists privacy requests with type, status, timestamps and user
  id, and never sees export contents; the page renders at 1280x800 and 360x800 with no horizontal overflow
  and axe reporting no serious or critical violations (Q-032).
- **AC-226** An erasure request for a user with a `PAID` order or an open auction is recorded as
  `DEFERRED` with a reason and removes no personal data; an `AWAITING_PAYMENT` order is cancelled first and
  does not by itself defer anonymization; once the obligations resolve the anonymization job completes it,
  or completes it at the 90-day cap, and removes contact fields, refresh tokens and role grants (FR-1307,
  RULE-1304).
- **AC-227** Anonymization sets the user status to `DELETED`, replaces the email with a non-routable
  `deleted+…@invalid` placeholder, sets display name to `Deleted user`, clears phone, city and password hash,
  revokes all refresh tokens, and leaves the user id and order/ledger/audit references intact; the erased
  email is free for a new registration (FR-1306, RULE-1303).
- **AC-228** Erasing the last active `ADMIN` returns `409 MARKETPLACE_LAST_ADMIN` and changes nothing
  (FR-1306, RULE-402, RULE-1303).
- **AC-229** A data export produces a ZIP archive containing `data.json` with the subject's profile,
  consents, listings, orders, bids, ratings, comments, inquiry messages, reports and audit entries about the
  user, with a download link valid for 24 hours; another user's request returns `403 MARKETPLACE_FORBIDDEN`;
  the export is audited and no plaintext password or token appears (FR-1303, RULE-1302).
- **AC-230** An `ADMIN` moves a privacy request from `REQUESTED` to `COMPLETED` or `CANCELLED`; completing an
  already completed or cancelled request returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`; each update
  writes one `audit_log` row and no update exposes export contents (FR-1312, RULE-1307).
- **AC-162** An admin can list privacy requests with type, status, timestamps and user id, but never export
  contents; a non-admin receives `403`, and the response is paginated.

## 5. Architecture and interface contracts (Architect)
Components: `privacy.api` (`PrivacyController`, `AdminPrivacyController`), `privacy.application`
(`RequestExport`, `DownloadExport`, `RequestErasure`, `CancelErasure`, `ListPrivacyRequests`,
`UpdatePrivacyRequestStatus`, `AnonymizeExpiredAccounts`, `RunRetention`), `privacy.domain` (`PrivacyRequest`,
`AnonymizationPlan`),
`privacy.infrastructure` (archive writer to the local media volume, repositories, scheduler). Contracts:
`contracts/api-v1.md` §14. Trust boundary: self-service for user endpoints; admin list/update never returns
export contents; export archive key is unguessable and signed for 24 h. Failure behaviour: anonymization per user in one transaction;
storage deletion retried by job. ADR-002 (pseudonymous ids), ADR-005 (local media), RULE-1303.

## 6. Persistence and migration (Database Expert)
`V013__privacy.sql`: `privacy_request` (DB-025, partial unique open request per type), anonymization support
columns already present on `app_user` (DB-001), retention indexes. The `chk_user_deleted_anonymized` check
requires a non-routable email, `display_name = 'Deleted user'`, no phone/city/password and
`anonymized_at`. Anonymization updates `app_user` (including clearing contact fields and resetting
`contact_sharing_enabled`), deletes `user_role` grants and refresh tokens, archives `listing`, deletes
`listing_image`, soft-deletes `listing_comment` and sets `inquiry_message.deleted_at`/`deleted_by` without
changing `body`. Ratings stay under the pseudonymous user id. No backfill. Legal retention of
orders/payments/ledger is
configured, never deleted by this feature.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/privacy/**`,
`backend/src/main/resources/db/migration/V013__privacy.sql`,
`frontend/src/features/privacy/{PrivacySettingsPage.tsx,ErasureDialog.tsx}`.
Steps: consent read/write; export assembler per module through read ports (including comments and ratings);
archive to the local media volume with expiry metadata; erasure state machine; anonymization plan executor;
deferral check against order and auction state; retention job; admin listing; frontend privacy page with
explicit confirmation text and grace countdown; tests tagged `feature-013`.
Discretion: archive JSON layout, batch size of jobs, exact placeholder format.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1301 | AC-140 | export | 202, archive content complete |
| TEST-1302 | AC-141 | second export, foreign/expired download | 429, 404, 410 |
| TEST-1303 | AC-142 | erasure request | PENDING_DELETION, tokens revoked, API blocked |
| TEST-1304 | AC-143 | cancel in grace | ACTIVE, sessions still revoked |
| TEST-1305 | AC-144 | run anonymization | no PII, DELETED, orders kept |
| TEST-1306 | AC-145 | erasure with paid order | DEFERRED, then anonymized |
| TEST-1307 | AC-146 | consent capture/withdrawal | versions stored, immediate revoke |
| TEST-1308 | AC-147 | retention twice | deleted once, run recorded |
| TEST-1309 | AC-139 | anonymize user with comment/rating | comment hidden, rating kept, export includes both |
| TEST-1310 | AC-148 | privacy page at 1280x800 and 360x800 | consent history, status, danger zone, axe clean |
| TEST-1311 | AC-149 | 429/409/410 and confirmation | mapped messages, preserved state, Cancel initial focus, polite announcement |
| TEST-1312 | AC-162 | admin lists privacy requests; non-admin | paginated metadata, no export contents; 403 |
| TEST-1313 | AC-193 | login and call endpoints while PENDING_DELETION | cancel/logout allowed; all others 403; cancel restores login requirement |
| TEST-1314 | AC-194 | anonymize user with inquiry messages | messages soft-deleted, body unchanged, content hidden |
| TEST-1315 | AC-195 | admin privacy page at 1280x800 and 360x800 | request metadata, no export contents, axe clean |
| TEST-1316 | AC-226 | erasure with paid order, open auction, unpaid order; resolve; run job | paid/auction DEFERRED then anonymized; unpaid cancelled; 90-day cap |
| TEST-1317 | AC-227 | anonymize and inspect user/refresh-token/role rows; re-register erased email | placeholders, no refresh tokens/roles; new user id |
| TEST-1318 | AC-228 | erase last active ADMIN | 409 MARKETPLACE_LAST_ADMIN; no change |
| TEST-1319 | AC-229 | export self/other; inspect archive | complete JSON, 24 h link, 403, audited, no secrets |
| TEST-1320 | AC-230 | valid and invalid privacy status transitions; inspect audit | state changes; 409; one audit row; no export contents |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-013`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/privacy`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-139…AC-149, AC-162, AC-193…AC-195 and AC-226…AC-230 verified; checks pass; no blocker/major findings;
anonymization proven to leave no PII by query-based assertions; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-005 answered 2026-12-11**: 30-day grace, then anonymization; financial records pseudonymized for 6
years; logs 90 days; audit 24 months. The retention values in this specification are therefore confirmed
policy, not proposals. AC-140…AC-147 and AC-139 stand. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-148, AC-149, AC-195.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/privacy`, entry from `/account` and footer; `/admin/privacy` for admins.
- **Layout and copy:** sections "Consent history", "Export your data", "Delete your account"; export status with request time and download link; erasure danger zone with "Request account deletion" and copy "Your account enters a 30-day grace period. You can cancel during that time. After 30 days your personal data is anonymized."; cancel action during grace.
- **Components and tokens:** `Card`, `DataTable` for consent history, `Button`, `Alert`, `ConfirmDialog`, `Dialog`, `Badge`, `EmptyState`.
- **Forms and validation:** export button disabled while a request is pending; erasure requires typed confirmation or a checked acknowledgement plus the dialog; download link is single-use/time-limited; no sensitive data in the URL.
- **State matrix:** loading; no requests; export REQUESTED/COMPLETED/expired; erasure REQUESTED/PENDING_DELETION/DEFERRED/COMPLETED/CANCELLED; 429; 409; 410; 5xx; success.
- **Accessibility and responsive:** consent table readable as cards at 360 px; dialog focus trap, initial focus Cancel, restore focus; status announced politely; axe clean.
- **Browser scenarios and evidence:** request export; throttle second export; request erasure; cancel erasure; expired download. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-148, AC-149, AC-195.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-148, AC-149 and AC-195.
- Any candidate change invalidates all previous reviews.
