# FEAT-003 — Identity: registration, login, logout and session security

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-007/Q-028: email + password only, no email verification; Q-010, Q-011,
  Q-020 and Q-026/Q-027 answered 2026-12-13: consent, single account type, registration grants `SELLER`,
  restricted `PENDING_DELETION` cancellation login, test-only no-`SELLER` fixture)
- Business owner / source references: SRC-1 "login, logout, authentication and authorization",
  "personal data security in accordance of EU GDPR"; SRC-2 account status and consent evidence;
  Q-026, Q-027, Q-028
- Depends on (FEAT IDs): FEAT-001, FEAT-002
- Requirement / RULE / NFR IDs: FR-301…FR-313, RULE-301…RULE-309, RULE-906, NFR-001, NFR-013, ADR-004,
  DB-001…DB-006

## 1. Business objective and boundaries (BA)
People must be able to create an account, sign in, stay signed in securely, sign out, and recover access.
Identity is the prerequisite for selling, bidding, buying, messaging, moderation and privacy rights.

Actors: visitor (register/login/reset), user (profile, password), system (lockout, token rotation).
In scope: email/password registration, login, refresh, logout, password reset request/confirm, profile
read/update, password change, consent capture, account status gating, lockout, rate limits.
Exclusions: email verification and MFA (Q-007), social login, SSO, organisation accounts, account
migration, marketing emails.

## 2. Functional requirements and workflows (BA)
- **FR-301** A visitor registers with email, password, display name, mandatory terms/privacy acceptance and
  optional marketing consent; the response returns the user and an access token and sets a refresh cookie.
- **FR-302** Registration rejects an existing email with `409 MARKETPLACE_EMAIL_TAKEN` and stores nothing.
- **FR-303** Login validates credentials, applies lockout rules and issues a new token family.
- **FR-304** Refresh rotates the refresh token and returns a new access token.
- **FR-305** Logout revokes the presented token family and clears the cookie; it always returns `204`.
- **FR-306** Password reset request always returns `202` with an identical body; a valid token lets the
  user set a new password, which revokes all sessions.
- **FR-307** An authenticated user can read and update display name, phone, city and the
  **contact-sharing** setting (default off).
- **FR-308** An authenticated user can change the password by supplying the current one; all sessions are
  revoked afterwards.
- **FR-309** Suspended, pending-deletion and deleted accounts are gated per RULE-309.
- **FR-310** Authentication endpoints are rate limited per RULE-106.
- **FR-311** Consent is recorded with document version and timestamp for terms, privacy, marketing and
  contact sharing.
- **FR-312** Enabling contact sharing publishes the seller's email and phone on their active listings;
  disabling it removes them on the next request (RULE-906).
- **FR-313** Registration grants the `SELLER` capability in addition to the implicit `USER` role; the
  capability is required to create or publish listings (RULE-401).

Flows: register → consent rows + account + tokens; login → lockout check → tokens; refresh → rotate or
revoke family on reuse; reset → token issued (logged, not emailed) → confirm → new password.

## 3. Business rules and edge cases (BA)
RULE-301…RULE-309 apply directly. Edge cases: email with different case is the same account; password
equal to the email local part is rejected; 5 failures within 15 min lock for 15 min even if the next
password is correct; refresh token reuse revokes the family and forces re-login on all devices; deleting a
password never leaves an `ACTIVE` account without credentials; a suspended user's refresh attempt returns
`403 MARKETPLACE_ACCOUNT_SUSPENDED` and revokes the token. Contact sharing can only be enabled by the
account owner and is never enabled implicitly by registration, listing publication or an order; enabling
sharing without a phone number is allowed (email only); a suspended or erased account exposes no contact
details regardless of the flag.

## 4. Acceptance criteria (BA)
- **AC-020** Registration with a unique email and a compliant password returns `201`, creates an `ACTIVE`
  account, and stores only an Argon2id hash (no plaintext in the database).
- **AC-029** Registration grants `SELLER`: the response `roles` contains exactly `USER` and `SELLER`; no
  other role is granted implicitly. A principal without `SELLER` is created only by the explicit test
  fixture (Q-027); seller-workspace behavior is tested in FEAT-005.
- **AC-021** Registration with an existing email in different case returns `409 MARKETPLACE_EMAIL_TAKEN`
  and creates no second account.
- **AC-022** Registration with a password shorter than 12 characters or missing character classes returns
  `400 MARKETPLACE_WEAK_PASSWORD` with a field error and creates no account.
- **AC-023** Login with valid credentials returns an access token with a 15-minute expiry and sets a
  refresh cookie with `HttpOnly`, `Secure`, `SameSite=Lax` and `Path=/api/v1/auth`.
- **AC-024** Five failed logins within 15 minutes cause the next attempt to return `423
  MARKETPLACE_ACCOUNT_LOCKED` even with the correct password.
- **AC-025** Refresh rotates the token; replaying a consumed refresh token returns `401
  MARKETPLACE_INVALID_REFRESH_TOKEN` and revokes every token in the family.
- **AC-026** Logout returns `204`, revokes the token family, and a subsequent refresh returns `401`.
- **AC-027** Password reset for an unknown email returns the same `202` body as for a known email, and a
  successful confirm revokes all existing sessions.
- **AC-028** Enabling contact sharing through `PATCH /api/v1/me` returns `200`, records a `CONTACT_SHARING`
  consent row with a timestamp, and writes an audit entry; disabling it records `false` and removes the
  contact fields from the authenticated profile response. There is no endpoint that enables sharing for
  another account. Public listing exposure is tested in FEAT-006 AC-064/AC-067.
- **AC-168** Registration without `TERMS` or `PRIVACY` consent returns `400
  MARKETPLACE_CONSENT_REQUIRED` and creates no account (FR-301, RULE-308).
- **AC-169** Login, registration, forgot-password and reset-password endpoints return `429
  MARKETPLACE_RATE_LIMITED` with `Retry-After` after their configured per-IP/per-account limits (FR-310, RULE-106).
- **AC-170** An authenticated user can update display name, phone and city with `PATCH /api/v1/me`; invalid
  values return `400 MARKETPLACE_VALIDATION_FAILED` and leave the profile unchanged (FR-307).
- **AC-171** Changing the password with the correct current password returns `204` and revokes every
  session; a wrong current password returns `401 MARKETPLACE_INVALID_CREDENTIALS` and revokes nothing
  (FR-308).
- **AC-205** A suspended account receives `403 MARKETPLACE_ACCOUNT_SUSPENDED` on login, refresh and every
  authenticated request; a `PENDING_DELETION` account can log in only to reach
  `POST /me/privacy/erasure/cancel` and logout, and receives `403 MARKETPLACE_ACCOUNT_PENDING_DELETION`
  elsewhere; a `DELETED` account cannot authenticate (FR-309, RULE-309, RULE-1303, Q-026).
- **AC-206** Registration stores `TERMS` and `PRIVACY` consent with document version and timestamp;
  optional marketing consent is recorded separately and defaults off; contact-sharing changes append
  `CONTACT_SHARING` consent rows with the new boolean and audit entries, and withdrawal sets `revokedAt`
  immediately (FR-311, RULE-308, RULE-1301).

- **AC-036** The login, registration, forgot-password and reset-password pages render at 1280x800 and 360x800 with labelled fields, visible focus, no horizontal overflow, and axe reporting no serious or critical violations; the profile page shows the contact-sharing switch with its current state and an explanation that enabling it makes the seller email and phone public.
- **AC-037** When login returns 401 or 423, registration returns 409 or 400, or any auth request returns 429 or 5xx, the page shows the mapped safe message in an error summary and, where applicable, an inline field error; it preserves the entered email, never echoes the password, prevents double submit, and moves focus to the error summary; an unknown code shows the generic message with the correlation id.

## 5. Architecture and interface contracts (Architect)
Components: `identity.api` (`AuthController`, `ProfileController`), `identity.application`
(`RegisterUser`, `LoginUser`, `RefreshSession`, `LogoutUser`, `RequestPasswordReset`,
`ConfirmPasswordReset`, `ChangePassword`, `UpdateProfile`), `identity.domain` (`Account`, `Session`,
`Consent`, `PasswordPolicy`, `ContactSharing`, plus a `SetContactSharing` use case),
`identity.infrastructure` (JPA adapters, Argon2 encoder, JWT issuer, mail stub). Contracts:
`contracts/api-v1.md` §3. Trust boundary: credentials cross the boundary only over TLS; tokens are never
logged; only the owner can change their own sharing consent; password-reset responses are uniform and do not
enumerate accounts (RULE-307). Failure behaviour: mail stub logs instead of sending (A-10). ADR-004.

## 6. Persistence and migration (Database Expert)
`V002__identity.sql`: `app_user` (DB-001), `user_role` (DB-002), `refresh_token` (DB-003),
`consent_record` (DB-004), `password_reset_token` (DB-005), `login_attempt` (DB-006). `user_role` is
created here so registration can grant `SELLER` before FEAT-004 runs. V002 also adds the deferred
foreign keys `audit_log.actor_id` and `idempotency_key.user_id` to `app_user`. Unique `email`, unique
`token_hash`, index `(email_hash, attempted_at DESC)` for lockout, partial index on active refresh tokens
by user. Anonymization columns exist from the start (RULE-1303). No backfill.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/identity/**`,
`backend/src/main/resources/db/migration/V002__identity.sql`,
`frontend/src/features/auth/{LoginPage.tsx,RegisterPage.tsx,ForgotPasswordPage.tsx,ResetPasswordPage.tsx}`,
`frontend/src/features/account/ProfilePage.tsx`.
Steps: account aggregate and password policy; Argon2 encoder; JWT issuer/validator; refresh rotation with
family tracking; lockout counter from `login_attempt`; consent writer; reset token; controllers; frontend
forms with Zod schemas; tests tagged `feature-003`.
Discretion: exact Argon2 parameter object, cookie name constant, token `jti` generation.
Local POC note (Q-009): the refresh cookie is `Secure` by default; a `COOKIE_SECURE=false` setting is allowed
**only** in the `local` profile so the POC also works when opened over plain HTTP on a non-localhost host.
`SameSite=Lax` and `HttpOnly` are never configurable.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-301 | AC-020 | register valid user | 201, hash stored |
| TEST-302 | AC-021 | register same email different case | 409, one row |
| TEST-303 | AC-022 | short password | 400, no row |
| TEST-304 | AC-023 | login | token TTL 900 s, cookie flags |
| TEST-305 | AC-024 | 5 failures then correct password | 423 |
| TEST-306 | AC-025 | replay consumed refresh | 401 + family revoked |
| TEST-307 | AC-026 | logout then refresh | 204 then 401 |
| TEST-308 | AC-027 | reset unknown vs known email | identical 202; sessions revoked |
| TEST-309 | AC-028 | enable then disable sharing | consent + audit rows; profile fields added then removed |
| TEST-310 | AC-029 | register | roles exactly USER+SELLER; no implicit admin/moderator |
| TEST-311 | AC-036 | auth/profile pages at 1280x800 and 360x800 | labelled fields, focus, no overflow, axe clean |
| TEST-312 | AC-037 | auth failures and unknown code | mapped summary, preserved email, no password echo, focus summary |
| TEST-313 | AC-168 | register without terms/privacy consent | 400 MARKETPLACE_CONSENT_REQUIRED; no account |
| TEST-314 | AC-169 | exceed auth limits | 429 with Retry-After; no token issued |
| TEST-315 | AC-170 | valid and invalid profile update | 200/400; invalid leaves profile unchanged |
| TEST-316 | AC-171 | change password with correct/incorrect current password | 204 + sessions revoked / 401 + no revocation |
| TEST-317 | AC-205 | suspended, pending-deletion and deleted accounts call auth/profile/privacy endpoints | suspended 403; pending only cancel/logout; deleted cannot authenticate |
| TEST-318 | AC-206 | register with/without optional consents; toggle sharing | versions/timestamps stored; marketing off by default; CONTACT_SHARING rows and audit; revokedAt set |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-003`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/auth src/features/account`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker (Testcontainers), Node 20+.

## 9. Definition of done
AC-020…AC-029, AC-036, AC-037, AC-168…AC-171, AC-205 and AC-206 verified; checks pass; no blocker/major
findings; no secrets in code; contact sharing is opt-in and audited; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-007 answered 2026-12-11**: email + password only; email verification and admin MFA are deferred. If
verification is added later, registration needs a `PENDING_VERIFICATION` state, a token table and a mail
flow (change request). **Q-006 answered**: contact sharing is an account-level consent implemented here and
consumed by FEAT-006/FEAT-009. **Q-020 answered 2026-12-13**: registration grants `SELLER`; only `SELLER` may create or publish listings.
**Q-010 answered 2026-12-13**: no legal entity/imprint page; registration requires a boolean EULA/terms
acceptance, with the legal text/version supplied later; privacy consent remains separate under RULE-308. **Q-015 answered 2026-12-13**:
contact sharing is account-level. **Q-011 answered 2026-12-13**: a single account type covers private and
professional sellers; no company profile, VAT ID or organisation account. Assumptions A-10 (stub mailer)
and A-13 (account-level granularity) apply.
Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-036, AC-037. AC-028 is an API/consent criterion; the profile UI coverage is
  included in AC-036.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/login`, `/register`, `/forgot-password`, `/reset-password?token=`, `/account`.
- **Layout and copy:** single-column auth card (max 420 px) with the heading "Sign in", "Create an account", "Reset your password"; account page sections "Profile", "Contact sharing", "Password", "Privacy". Contact-sharing copy: "When this is on, your email and phone appear on your active listings. You can turn it off at any time."
- **Components and tokens:** `FormField`, `Input`, `Checkbox`, `Button`, `Alert`, `ErrorSummary`, `InlineError`, password show/hide control, contact-sharing switch; focus and error tokens.
- **Forms and validation:** email `type=email` with `autocomplete=email`; password 12-128 with show/hide control and `autocomplete=current-password`/`new-password`; terms/privacy required and unchecked by default; marketing and contact sharing optional; validation on blur then on submit; preserved values; one submit guard.
- **State matrix:** idle; submitting with `aria-busy`; success (redirect or "Signed in"); 401 invalid credentials; 423 lockout with retry time; 409 email taken; 400 weak password/consent; 429 rate limit; 403 suspended/pending deletion full-page state; 5xx safe fallback; contact sharing on/off with immediate explanation; unsaved profile changes confirmation.
- **Accessibility and responsive:** labelled inputs, error association, focus to summary, password never announced; 44 px controls; no horizontal overflow at 360 px; axe clean; keyboard-only pass.
- **Browser scenarios and evidence:** register with a weak password; login with wrong password; lockout message; enable and disable contact sharing; open the public listing detail to see contact appear/disappear. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-028, AC-036, AC-037.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-028, AC-036 and AC-037.
- Any candidate change invalidates all previous reviews.
