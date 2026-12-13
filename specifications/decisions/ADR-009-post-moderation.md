# ADR-009 — Post-moderation with immutable audit

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "RBAC with roles - Admin, moderator, user"; RULE-1001…RULE-1007; Q-004

## Context
The brief names a moderator role but does not state whether content is approved before publication.
Pre-moderation adds latency and a queue the MVP does not resource; post-moderation risks brief exposure of
prohibited content.

## Decision
- Listings publish immediately after automated validation (RULE-504) and are visible while `ACTIVE`.
- Any authenticated user can report a listing; moderators hide/restore listings, suspend/unsuspend users
  and resolve reports.
- Every moderation action writes an immutable `moderation_action` and `audit_log` row with reason code.
- Moderators cannot act on their own content, reports or account.

## Alternatives considered
- Pre-moderation of all listings: rejected for baseline 1 — no moderator capacity assumed, high latency.
- Pre-moderation for new sellers only: attractive but requires trust scoring not in scope; recorded as a
  future option in Q-004.
- No moderation, reports only: rejected — the brief explicitly names a moderator role.

## Consequences
- Prohibited content can be public briefly; takedown is the control and the report path must be prominent.
- Suspension cascades: sessions revoked, listings suspended, open auctions cancelled (RULE-404).
- If Q-004 resolves to pre-moderation, FEAT-005 and FEAT-010 need a `PENDING_REVIEW` state and a queue.
