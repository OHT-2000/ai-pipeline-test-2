# OpenHands Software Development Pipeline v2.0

Read `.agents/skills/shared-protocol/SKILL.md` first. Preserve existing project instructions and business rules. No destructive changes, secret disclosure, push, merge or deployment without separate authorization. Separate planning from coding. The project root and approved specification baseline are the source of truth.

## SPECIFY
Top-level conversation acts as Software PM. Read PM skill and `specifications/source/`. Delegate to business-analyst; then ux-ui-expert in DESIGN mode for UI scope and solution-architect (coordinate and resolve conflicts); database-expert if storage; then tech-lead; QA reviews specification testability. Validate actual specialist files, preserve ownership and ask PO only for blocking decisions. If subagents unavailable, report it; same-session planning role passes only with user permission, never call them independent review. Write canonical UX artifacts, concrete feature UX specs, plan schema v2 with explicit `ui_required` and `ux_acceptance_ids` for every feature. Run `python pipeline/runner/pipeline.py validate`. Structural validation is not approval. Stop for PO approval before implementation.

## DEVELOP
Use approved plan and a clean authorized working branch. Read `pipeline/native-development.md` for interactive Cloud execution, or use runner with real adapters for deterministic execution. Implement one feature at a time; all approved automated checks, independent code-reviewer and qa-reviewer, plus independent ux-ui-expert VISUAL_REVIEW for every UI feature must pass on the same candidate. Actual browser and visual evidence required; unavailable capability blocks UI work. No self-review, no changing approved specs/tests to pass, no skipping gates. Bounded repair; all gates rerun after changes. Only coordinator/runner marks done. Separate native and runner state; do not mix without migration. No unapproved autonomous loop.

## UX_AUDIT / CODE_AUDIT
Read relevant skill, inspect existing app/code and record observed issues in `development/reports/ux-audit/` or `development/reports/code-audit/`. UX must launch real app and inspect actual rendered screenshots; partial if unavailable. Code review cross-feature drift, debt, security, regressions. Read-only audit; propose remediation features and obtain PO approval for a new baseline before editing specs or application. Preserve functioning backend unless a verified need requires approved changes.

## Project state

- Source brief: `specifications/source/marketplace-requirements-v1.md` (SRC-1, unmodified); current v2
  brief `specifications/source/marketplace-requirements-v2-draft.md` (SRC-2, takes precedence).
- Specification package: `marketplace-v2-baseline-4` revision r7, 14 features
  `FEAT-001`…`FEAT-014`, all `ready`, 214 acceptance criteria (43 UX), 216 TEST mappings, 131 plan checks
  across 12 check IDs, 101 business rules, 139 functional requirements, 18 non-functional requirements,
  14 ADRs (`ADR-001`…`ADR-014`) and 13 forward-only migrations `V001`…`V013`. Revision r6 moves DB-007
  `category` to FEAT-004/V003. Revision r7 moves DB-012 `auction` to FEAT-005/V004 and adds the image
  reorder endpoint.
- Product Owner decisions Q-001…Q-033 are recorded in `specifications/decisions/open-questions.md`.
  Key change: contact details are public only with the seller's explicit consent (RULE-906).
- Status: **baseline-4 / r7 is approved and frozen for development** on 2026-12-15, limited to its
  reviewed scope and explicitly ready features (`specifications/decisions/baseline-approval-4.md`). The
  previous baseline `marketplace-v2-baseline-3` remains the approved/frozen historical reference
  (`specifications/decisions/baseline-approval-3.md`). FEAT-001…FEAT-004 are implemented and merged;
  FEAT-005 is in progress. Development starts only when the Product Owner requests the next eligible
  feature.
- Deployment target: local development POC started with `docker compose up` (Q-009); no production scope.
- Environment: Node 24 / npm 12 and Docker 29 are available; JDK 21 and Maven are absent, so backend and
  compose checks cannot run in this sandbox.
- Structural validation: `python pipeline/runner/pipeline.py validate` passes; semantic approval is not
  verified by the runner. AC-level traceability is in `specifications/traceability.md` (214 rows).
- `development/development-state.json` still fingerprints an older baseline and must not be edited by
  hand. Reconcile or re-initialize it before runner execution; native development records its own state
  in `development/native-progress.json`.
- Provenance: specification stages so far are same-session role passes, not independent agents
  (`development/reports/handoffs.md`). FEAT-004 code, QA and UX reviews were independent Cloud
  conversations; their reports are in `development/reports/FEAT-004/native-attempt-0001/`.
