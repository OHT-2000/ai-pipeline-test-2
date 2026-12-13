# FEAT-014 — Listing comments

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (SRC-2 requires listing comments; Q-017 answered 2026-12-13: public plain text, 24-month retention)
- Business owner / source references: SRC-2 "listing comments" and "moderator can delete inappropriate
  comments"; Q-017, Q-032
- Depends on (FEAT IDs): FEAT-003, FEAT-005, FEAT-010, FEAT-002, FEAT-006
- Requirement / RULE / NFR IDs: FR-1401…FR-1409, RULE-1401…RULE-1408, NFR-009, NFR-013, ADR-004,
  ADR-005, DB-029

## 1. Business objective and boundaries (BA)
Buyers need a public, low-friction way to ask a question or share relevant information about a listing
without opening a private inquiry. Sellers and moderators need a way to remove abusive or irrelevant
comments without erasing the audit trail.

Actors: anonymous reader (reads), authenticated user (posts, edits and deletes own), moderator/admin
(deletes any with a reason), system (rate limits, soft delete).
In scope: public comment list on a visible listing, authenticated create, author edit within 15 minutes,
author soft delete, moderator soft delete with audit, comment counts on listing cards and detail,
pagination.
Exclusions: private messaging (FEAT-009), threaded replies, reactions, mentions, attachments, edit history,
rich text, notifications, comment reporting (a listing report covers the listing).

## 2. Functional requirements and workflows (BA)
- **FR-1401** A visible listing shows its comments newest-first, paginated, with the total visible count.
- **FR-1402** An authenticated user may post a plain-text comment of 1–1000 characters on a visible
  listing.
- **FR-1403** A comment is rejected when the body is empty, only whitespace, over 1000 characters or
  contains HTML.
- **FR-1404** The author may soft-delete their own comment; it disappears from public lists.
- **FR-1405** A moderator or admin may soft-delete any comment with a reason code and notes; the action is
  audited as `DELETE_COMMENT`.
- **FR-1406** Comments on draft, hidden, suspended or archived listings are not shown, and new comments
  are rejected; `ACTIVE`, `SOLD` and `EXPIRED` listings keep their comments public.
- **FR-1407** Comment creation is rate-limited per user; the limit is 20 comments per hour.
- **FR-1408** Public comment payloads never contain email, phone or user ids.
- **FR-1409** The author may edit their own visible comment within 15 minutes of posting; the body is
  revalidated and `editedAt` is set; a stale `version` returns `409 MARKETPLACE_VERSION_CONFLICT` and an
  edit after the window returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`.

Flows: open listing → read comments → log in → post → comment appears → author or moderator deletes →
comment disappears but remains in the database with `deleted_at`.
Failure: unauthenticated post → `401`; non-visible listing → `404`; invalid body → `400`; rate limit →
`429`; deleting another author's comment as a user → `403`.

## 3. Business rules and edge cases (BA)
RULE-1401 (visibility), RULE-1402 (body), RULE-1403 (plain text), RULE-1404 (author delete), RULE-1405
(moderator delete and audit), RULE-1406 (listing state), RULE-1407 (rate limit), RULE-1408 (no PII).

Edge cases: a listing hidden after comments exist hides the whole thread; a deleted comment keeps its row
and `deleted_at` for audit but is never returned; deleting an already deleted comment is idempotent `204`;
a moderator may delete their own comment through the author path without a reason, or through moderation
with a reason; concurrent posts are allowed and ordered by `created_at, id`; a suspended user cannot post;
an erased account's comments are anonymized or soft-deleted per FEAT-013.

## 4. Acceptance criteria (BA)
- **AC-154** An authenticated user posting a valid comment on a visible listing receives `201` with the
  comment body, author display name and timestamp; the comment appears first in the public list.
- **AC-155** A comment that is empty, whitespace-only, longer than 1000 characters or contains HTML is
  rejected with `400 MARKETPLACE_INVALID_MESSAGE` and is not stored.
- **AC-156** The author deleting their own comment receives `204`; the comment is absent from public lists
  and detail previews, and the row retains `deleted_at`.
- **AC-157** A moderator deleting another user's comment with a reason receives `200`; the comment is
  hidden and a `DELETE_COMMENT` moderation action with `targetType=COMMENT` is recorded.
- **AC-158** Comments are returned only for listings visible to the caller; a draft, hidden, suspended or
  archived listing returns `404` for its comment list and rejects new comments, while `ACTIVE`, `SOLD` and
  `EXPIRED` listings keep their comments public.
- **AC-159** A user posting more than 20 comments in one hour receives `429 MARKETPLACE_RATE_LIMITED`;
  the 21st comment is not stored.
- **AC-160** The listing detail renders the comment count, a paginated comment list, a composer for
  authenticated users and a login action for anonymous users at 1280x800 and 360x800; posting and deleting
  update the list without a full reload; axe reports no serious or critical violations.
- **AC-196** The author edits their own comment within 15 minutes; the response sets `editedAt` and the list
  shows an "edited" label; a stale `version` returns `409 MARKETPLACE_VERSION_CONFLICT`, a non-author
  returns `403 MARKETPLACE_NOT_OWNER`, an edit after 15 minutes or on a deleted comment returns `409
  MARKETPLACE_INVALID_STATE_TRANSITION`, and an invalid body returns `400` without changing the stored
  comment (FR-1409, RULE-1403, RULE-403, RULE-508).
- **AC-197** A moderator deletes another user's comment from the report detail with a required reason;
  the comment disappears from the public list, the action is announced, and the `DELETE_COMMENT` action
  appears in moderation history; cancelling leaves the comment unchanged; the control is keyboard
  operable at 1280x800 and 360x800 and axe reports no serious or critical violations (FR-1405, RULE-1404).
- **AC-231** A public comment list and each comment payload contain only the comment id, body, author
  display name, timestamps, `editedAt` and `version`; no email, phone or user id appears in any public
  response (FR-1408, RULE-1408).
- **AC-232** Deleting an already deleted comment returns `204` and writes no second row; a suspended user
  posting returns `403 MARKETPLACE_ACCOUNT_SUSPENDED` and stores no comment (FR-1402, FR-1404, RULE-1401,
  RULE-1403).

## 5. Architecture and interface contracts (Architect)
Components: `catalog.api` (`ListingCommentController`), `catalog.application` (`PostComment`,
`EditOwnComment`, `DeleteOwnComment`, `ListComments`), `catalog.domain` (`ListingComment`), `catalog.infrastructure`
(repository); moderation deletion enters through `moderation.application.DeleteComment` and publishes an
audit record. Contracts: `contracts/api-v1.md` §15. Trust boundary: public reads, authenticated writes,
author-or-moderator deletes. Failure behaviour: a failed post writes nothing; a failed moderation delete
leaves the comment visible and records no action. ADR-004 for authentication, ADR-005 for media (no media
in comments).

## 6. Persistence and migration (Database Expert)
`V011__comments.sql`: `listing_comment` (DB-029) with `listing_id`, `author_id`, `body`, `created_at`,
`edited_at`, `version`, `deleted_at`, `deleted_by`; check constraint on trimmed length; indexes for visible
listing comments and author history. Edits increment `version` and set `edited_at`. Soft delete only; no
hard delete in baseline-4. Retention: minimum 24 months, with no automated hard delete in baseline-4;
comments follow the listing retention and account erasure rules in
FEAT-013.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/catalog/**`,
`backend/src/main/resources/db/migration/V011__comments.sql`,
`frontend/src/features/comments/{CommentList.tsx,CommentComposer.tsx,CommentItem.tsx}`.
Steps: comment aggregate with body normalization; repository query filtering `deleted_at IS NULL` and
visible listing state; rate limiter keyed by user; moderation command with audit; DTO mapping without user
id; controller; frontend list/composer with optimistic-free refetch and focus management; tests tagged
`feature-014`.
Discretion: exact pagination size, copy, and whether the detail preview shows three or five comments.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1401 | AC-154 | valid comment | 201, first in list |
| TEST-1402 | AC-155 | empty / 1001 chars / HTML | 400, not stored |
| TEST-1403 | AC-156 | author delete twice | 204, hidden, `deleted_at` set |
| TEST-1404 | AC-157 | moderator delete with reason | hidden, audit action |
| TEST-1405 | AC-158 | comments on hidden/draft listing | 404, post rejected |
| TEST-1406 | AC-159 | 21 comments in an hour | 429, 21st not stored |
| TEST-1407 | AC-160 | UI post/delete at two widths | list updates, no overflow, axe clean |
| TEST-1408 | AC-196 | edit own comment; stale/non-author/late/deleted/invalid | editedAt; 409/403 NOT_OWNER/409/409/400; stored body unchanged |
| TEST-1409 | AC-197 | moderator delete from report detail; cancel | hidden, history entry, unchanged on cancel, axe clean |
| TEST-1410 | AC-231 | inspect public comment list/detail payloads | no email, phone or user id |
| TEST-1411 | AC-232 | delete deleted comment; suspended user posts | 204, one action; 403, no row |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-014`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/comments`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-154…AC-160, AC-196, AC-197, AC-231 and AC-232 verified; checks pass; no blocker/major findings; soft
delete and audit verified; no PII in payloads; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-017 answered 2026-12-13**: public plain-text comments, 1–1000 characters, author soft delete,
moderator soft delete with reason and audit, 20/h/user, 24-month retention. Confirmed by the Product
Owner; baseline-4 is a candidate pending Product Owner approval; implementation starts only when the Product Owner requests the next eligible feature.
Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-160, AC-196, AC-197.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/listings/:id` (comments section), `/moderation/reports/:id` (delete comment action).
- **Layout and copy:** "Comments (12)" heading; newest first; each item shows author display name, relative
  time with an absolute tooltip, an "edited" label, body and "Edit"/"Delete" actions only when allowed; composer placeholder
  "Ask about this item"; anonymous users see "Log in to comment"; empty state "No comments yet. Start the
  conversation."
- **Components and tokens:** `CommentList`, `CommentItem`, `CommentComposer`, `Textarea`, `Button`,
  `InlineError`, `EmptyState`, `Pagination`, `Dialog` for moderator reason, `Alert`.
- **Forms and validation:** counter from 900, hard stop at 1000; submit disabled while empty; HTML rejected
  with a plain-language message; draft preserved on recoverable error.
- **State matrix:** loading; empty; populated; anonymous; authenticated; submitting; invalid; rate-limited;
  author delete; moderator delete; deleted; listing hidden; 5xx.
- **Accessibility and responsive:** composer labelled; character count announced at thresholds; new comment
  focus and "Comment posted" announcement; deletion announces and returns focus to the heading; single
  column at all widths; axe clean.
- **Browser scenarios and evidence:** post as user; delete own; delete as moderator with reason; anonymous
  read; rate limit. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-160, AC-196, AC-197.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-160, AC-196 and AC-197.
- Any candidate change invalidates all previous reviews.
