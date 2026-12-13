# FEAT-009 — Buyer–seller inquiry threads

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-006 answered 2026-12-11: seller email/phone visible only with the
  seller's explicit contact-sharing consent; threads remain the private channel)
- Business owner / source references: SRC-1 "contact details", "personal data security in accordance of EU
  GDPR guidelines"; SRC-2 private inquiries; Q-006, Q-030
- Depends on (FEAT IDs): FEAT-003, FEAT-005, FEAT-002, FEAT-006
- Requirement / RULE / NFR IDs: FR-901…FR-908, RULE-901…RULE-905, RULE-902, RULE-906, NFR-001, NFR-013,
  DB-017, DB-018

## 1. Business objective and boundaries (BA)
Buyers need to ask sellers questions (condition, dimensions, collection) without either party publishing
personal contact data. Threads keep conversations inside the platform and protect participant privacy;
message bodies are visible only to the buyer and seller.

Actors: buyer (opens thread, sends messages), seller (answers, closes thread); no admin message-read
endpoint exists in baseline-4. In scope: open-or-get thread, message list, send message, close thread,
read receipt timestamps, rate limiting, contact-detail gating on orders (consumed from FEAT-008).
Exclusions: attachments, push/email notifications (EXC-04), message editing or deletion, group threads,
real-time sockets, translation.

## 2. Functional requirements and workflows (BA)
- **FR-901** An authenticated buyer opens an inquiry on a listing; an existing thread is returned instead of
  a duplicate.
- **FR-902** Participants list their threads by role (buyer/seller) ordered by last activity.
- **FR-903** A participant reads a thread with its messages in chronological order.
- **FR-904** A participant sends a message of 1–2000 plain-text characters; the thread's last activity
  updates.
- **FR-905** The seller closes a thread; a closed thread rejects new messages but remains readable.
- **FR-906** A thread can be opened whether or not the seller enabled contact sharing; when sharing is
  enabled the listing already exposes email and phone (RULE-902 case 1) and the thread remains an
  alternative channel.
- **FR-908** Sending messages is rate limited per RULE-106; exceeding the limit returns `429
  MARKETPLACE_RATE_LIMITED` with `Retry-After` and stores nothing.
- **FR-907** No inquiry request or response contains an email address or phone number, even when the seller
  enabled contact sharing (RULE-902).

Flows: open thread → seller replies → buyer replies → seller closes. Failure: non-participant read →
`404`; own listing → `403`; closed thread message → `409`; invalid body → `400`; rate limit → `429`.

## 3. Business rules and edge cases (BA)
RULE-901 (one thread per listing and buyer), RULE-902 (three-case contact exposure), RULE-903 (message
content and rate limit), RULE-904 (closed thread read-only), RULE-905 (confidentiality), RULE-906 (seller
contact-sharing consent).

Edge cases: opening a thread on a sold listing is allowed while the listing is reachable; opening on a
suspended listing returns `404`; a message containing `<script>` is rejected rather than sanitised;
whitespace-only message is rejected; the seller replying first is allowed; an erased user's messages are
soft-deleted without mutating the stored body, so their content is no longer returned (FEAT-013);
a thread with no messages still appears in the seller's list; a seller
who enables sharing after a thread started does not retroactively add contact details to existing
messages, but the listing detail shows them immediately; a seller who disables sharing keeps existing
threads readable but their contact details disappear from the listing.

## 4. Acceptance criteria (BA)
- **AC-100** A buyer opening an inquiry on an `ACTIVE` listing receives a thread with exactly the buyer and
  the seller as participants; opening it again returns the same thread id and creates no second thread.
- **AC-101** The seller attempting to open an inquiry on their own listing receives `403
  MARKETPLACE_SELF_PURCHASE`, and no thread is created.
- **AC-102** A user who is neither buyer nor seller receives `404 MARKETPLACE_NOT_FOUND` when reading or
  writing in a thread, while both participants receive `200`.
- **AC-103** Sending a message containing HTML or longer than 2000 characters returns `400
  MARKETPLACE_INVALID_MESSAGE`; a valid message is stored with sender and timestamp and updates the thread's
  last activity.
- **AC-104** After the seller closes a thread, a new message returns `409 MARKETPLACE_THREAD_CLOSED`, and
  both participants can still read the full history.
- **AC-105** No inquiry endpoint returns an email address or phone number of either participant in any
  status, regardless of the seller's contact-sharing setting; only display name and city are exposed.
- **AC-106** A buyer can open a thread on a listing whose seller enabled contact sharing, and on one whose
  seller did not; in the first case the listing detail already contains the seller's email and phone and the
  thread response still omits them, and in the second case the detail exposes only display name and city
  and the thread is the only channel offered.

- **AC-107** The inquiry list and thread render at 1280x800 and 360x800 with participant names, message history, timestamps, a plain-text composer with a character counter, and a close action for the seller; a closed thread is read-only with an explanation; no email or phone is rendered; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-108** A 400 MARKETPLACE_INVALID_MESSAGE, 409 MARKETPLACE_THREAD_CLOSED or 404 not-participant response shows the mapped safe message, preserves the typed message for a retry, focuses the composer or alert, and does not reveal whether the thread exists; a successful send appends the message and announces it politely.
- **AC-188** A participant exceeding the message rate limit receives `429 MARKETPLACE_RATE_LIMITED` with
  `Retry-After`; no message row is created (FR-908).
- **AC-164** A participant lists their own threads newest-first with pagination and opens the thread
  detail; a non-participant receives `404`; an anonymous caller receives `401`.
- **AC-219** An `ADMIN` or `MODERATOR` who is not a participant receives `404` from every inquiry read and
  write endpoint; no admin-only message-read route exists, and moderation history responses contain no
  message bodies (FR-903, RULE-905).
- **AC-220** `GET /inquiries?role=buyer` returns only threads where the caller is the buyer and
  `role=seller` only threads where the caller is the seller; an invalid role returns `400
  MARKETPLACE_INVALID_FILTER`; results are ordered by last activity with pagination (FR-902).

## 5. Architecture and interface contracts (Architect)
Components: `communication.api` (`InquiryController`), `communication.application` (`OpenInquiry`,
`ListInquiries`, `GetInquiry`, `SendMessage`, `CloseInquiry`), `communication.domain` (`Inquiry`, `Message`),
`communication.infrastructure` (repositories). Contracts: `contracts/api-v1.md` §10. Trust boundary:
participant-only access enforced by relationship check, not by id knowledge. Failure behaviour: message
write and thread activity update in one transaction. RULE-905 (no admin message-read endpoint).

## 6. Persistence and migration (Database Expert)
`V008__inquiries.sql`: `inquiry_thread` (DB-017, unique `(listing_id, buyer_id)`, party check),
`inquiry_message` (DB-018, body length check, `deleted_at`/`deleted_by` soft-delete columns). Indexes for
buyer/seller thread lists ordered by `last_message_at` and for message history. No backfill. Retention:
erasure sets the soft-delete fields; the stored body is retained and never returned.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/communication/**`,
`backend/src/main/resources/db/migration/V008__inquiries.sql`,
`frontend/src/features/inquiries/{InquiryListPage.tsx,InquiryThreadPage.tsx,MessageComposer.tsx}`.
Steps: thread aggregate with open-or-get semantics; participant guard; message validation (trim, HTML
rejection, length); close transition; projections without personal data; controllers; frontend thread list
and composer with optimistic update disabled; tests tagged `feature-009`.
Discretion: read-receipt marking policy, pagination of long threads, polling interval.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-901 | AC-100 | open twice | same thread id |
| TEST-902 | AC-101 | seller opens on own listing | 403, no thread |
| TEST-903 | AC-102 | stranger reads/writes | 404 |
| TEST-904 | AC-103 | HTML, 2001 chars, valid | 400, 400, stored |
| TEST-905 | AC-104 | message after close | 409, history readable |
| TEST-906 | AC-105 | serialized responses with sharing on and off | no email/phone fields |
| TEST-907 | AC-106 | thread on sharing-on and sharing-off listing | thread opens; contact only on listing detail |
| TEST-908 | AC-107 | inquiry thread at 1280x800 and 360x800 | chronology, composer, closed state, axe clean |
| TEST-909 | AC-108 | 403/404/409/429 and composer errors | mapped messages, preserved draft, focus alert |
| TEST-910 | AC-164 | list threads, foreign/anonymous read | own threads newest-first; 404; 401 |
| TEST-911 | AC-188 | exceed message rate limit | 429 with Retry-After; no message row |
| TEST-912 | AC-219 | ADMIN/MODERATOR non-participant reads/writes; inspect routes/history | 404; no admin read route; no message bodies |
| TEST-913 | AC-220 | list as buyer/seller; invalid role | role-scoped results; 400; newest-first |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-009`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/inquiries`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-100…AC-108, AC-164, AC-188, AC-219 and AC-220 verified; checks pass; no blocker/major findings; no
contact details or message bodies exposed to admins; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-006 answered 2026-12-11** (different from the recommendation): seller email and phone **are** shown
publicly, but only after the seller explicitly enables contact sharing (RULE-906, FEAT-003 AC-028); the
thread remains the private channel and never echoes contact details. Consequence for this feature: the
"contact details hidden" assumption is replaced by a three-case model (AC-105, AC-106), and the seller
gains a privacy setting that is audited. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-107, AC-108.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/inquiries`, `/inquiries/:id`; "Ask the seller" entry from listing detail.
- **Layout and copy:** list with buyer/seller tabs and last-activity time; thread with participant display names, chronological messages, timestamp per message, composer "Write a message", counter, "Send", seller-only "Close conversation"; closed state "This conversation is closed. You can still read it."
- **Components and tokens:** `Tabs`, `MessageBubble`, `Textarea`, `Button`, `Alert`, `EmptyState`, `Skeleton`, `Badge`.
- **Forms and validation:** 1-2000 plain-text characters, HTML rejected, whitespace-only rejected, counter, Enter does not send without the button, preserved message on failure, single-flight send.
- **State matrix:** loading; empty list; populated; closed thread; 400 invalid message; 403 own listing; 404 non-participant; 409 closed; 429; 5xx; success.
- **Accessibility and responsive:** message list has an accessible label; new message announced politely; composer labelled; focus to alert on failure; fixed composer respects the safe area; cards at 360 px; axe clean.
- **Browser scenarios and evidence:** open a thread; send a valid message; send HTML; close as seller; non-participant direct link. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-107, AC-108.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-107 and AC-108.
- Any candidate change invalidates all previous reviews.
