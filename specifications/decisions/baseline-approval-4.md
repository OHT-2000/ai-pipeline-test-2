# Baseline approval — `marketplace-v2-baseline-4` (candidate)

- Baseline: `marketplace-v2-baseline-4`, specification package revision r5.
- Status: **CANDIDATE — pending Product Owner approval. Not approved, not frozen, not an implementation
  contract.**
- Supersedes: `marketplace-v2-baseline-3` (approved and frozen 2026-12-13; now historical).
- Requested by: Software PM, after the baseline-3 remediation inspection.
- Scope: specification package only. No implementation, no deployment and no feature completion.

## Candidate scope

| Item | Candidate value |
|---|---|
| Features | 14: FEAT-001 … FEAT-014, all `ready` |
| Acceptance criteria | 214, unique; 43 are UX acceptance IDs |
| Test mappings | 216 |
| Plan checks | 131 assigned check runs across 12 check IDs |
| Business rules | 101: RULE-101 … RULE-1408 |
| Functional requirements | 139: FR-101 … FR-1409 |
| Non-functional requirements | 18: NFR-001 … NFR-018 |
| Architecture decisions | 14: ADR-001 … ADR-014 |
| Migrations | 13: V001 … V013, forward-only |
| Deployment target | Local development POC with `docker compose up` (Q-009); no production scope |

## Remediation themes carried into r5

1. Scope boundaries: comments are FEAT-014; inquiries and messaging are FEAT-009; no inquiry endpoints in
   FEAT-008.
2. Order lifecycle: at most one active order per listing; cancelled/expired history does not block resale;
   expiry returns a fixed-price listing to `ACTIVE` and an auction listing to `EXPIRED` (Q-024/Q-025).
3. Privacy and GDPR: restricted `PENDING_DELETION` login only for erasure cancellation; inquiry-message
   soft-delete; comment erasure; `order_rating` retention (Q-026/Q-029/Q-030/Q-031).
4. Moderation: report resolution, immutable audit, self-moderation conflict, and suspension authority
   (RULE-1003, AC-204).
5. Comments: dedicated feature with edit, moderator delete, rate limit, privacy and retention rules.
6. Ratings: immutable one-rating-per-completed-order model and aggregate display.
7. Dependency ownership: comments precede telemetry and privacy; privacy depends on comments and inquiries.
8. Traceability: `specifications/traceability.md` links all 214 ACs to FR/RULE/NFR and TEST; every defined
   FR and RULE has at least one AC link.

## Verification evidence

- `python pipeline/runner/pipeline.py validate` passes: 14 features; semantic approval is not verified by
  the runner.
- Every plan acceptance ID exists in its feature and every feature AC exists in the plan: 214/214.
- Every acceptance criterion has a test mapping: 214/214.
- Every UX acceptance ID has a UI test mapping and a UX gate: 43/43.
- Plan check IDs and feature check blocks agree for all 14 features.
- Feature priorities and dependencies are acyclic and ordered.
- Traceability matrix: 214 rows; no dangling FR/RULE/NFR/ADR link; no uncovered FR or RULE. Retired AC
  identifiers are listed in the matrix header and are not counted as missing coverage.
- Error-code catalogue: 54 defined, 54 used.
- No duplicate AC or TEST IDs.

## Required next action

1. Product Owner reviews this candidate and either approves/freezes it or returns changes.
2. On approval, record the approval here and re-initialize `development/development-state.json` for
   `marketplace-v2-baseline-4`. Do not hand-edit the current baseline-3 state.
3. Start the first eligible feature only after approval and explicit request.

## Provenance and limits

- All specialist stages are same-session role passes, not independent agents
  (`development/reports/handoffs.md`). This candidate does not claim independent review.
- The Cloud sandbox has no JDK or Maven, so backend and compose checks cannot run here. Structural
  validation and documentation checks were run.
