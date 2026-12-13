# OpenHands Software Development Pipeline v2.0

Read `.agents/skills/shared-protocol/SKILL.md` first. Preserve existing project instructions and business rules. No destructive changes, secret disclosure, push, merge or deployment without separate authorization. Separate planning from coding. The project root and approved specification baseline are the source of truth.

## SPECIFY
Top-level conversation acts as Software PM. Read PM skill and `specifications/source/`. Delegate to business-analyst; then ux-ui-expert in DESIGN mode for UI scope and solution-architect (coordinate and resolve conflicts); database-expert if storage; then tech-lead; QA reviews specification testability. Validate actual specialist files, preserve ownership and ask PO only for blocking decisions. If subagents unavailable, report it; same-session planning role passes only with user permission, never call them independent review. Write canonical UX artifacts, concrete feature UX specs, plan schema v2 with explicit `ui_required` and `ux_acceptance_ids` for every feature. Run `python pipeline/runner/pipeline.py validate`. Structural validation is not approval. Stop for PO approval before implementation.

## DEVELOP
Use approved plan and a clean authorized working branch. Read `pipeline/native-development.md` for interactive Cloud execution, or use runner with real adapters for deterministic execution. Implement one feature at a time; all approved automated checks, independent code-reviewer and qa-reviewer, plus independent ux-ui-expert VISUAL_REVIEW for every UI feature must pass on the same candidate. Actual browser and visual evidence required; unavailable capability blocks UI work. No self-review, no changing approved specs/tests to pass, no skipping gates. Bounded repair; all gates rerun after changes. Only coordinator/runner marks done. Separate native and runner state; do not mix without migration. No unapproved autonomous loop.

## UX_AUDIT / CODE_AUDIT
Read relevant skill, inspect existing app/code and record observed issues in `development/reports/ux-audit/` or `development/reports/code-audit/`. UX must launch real app and inspect actual rendered screenshots; partial if unavailable. Code review cross-feature drift, debt, security, regressions. Read-only audit; propose remediation features and obtain PO approval for a new baseline before editing specs or application. Preserve functioning backend unless a verified need requires approved changes.

## Project state

- Active baseline: `marketplace-v2-baseline-2` (design revision r2), **APPROVED and FROZEN 2026-12-13**;
  runner state initialised once; no feature implemented.
- Previous baseline: `marketplace-v2-baseline-1` approved and frozen 2026-12-13; runner state archived at
  `development/reports/state/marketplace-v2-baseline-1-state.json`.
- Direction A (`Refined Marketplace`) approved by the Product Owner 2026-12-13 and folded into baseline-2.
- 14 features (`FEAT-001`…`FEAT-014`), all `ready`; 142 acceptance criteria; 46 plan checks; ADR-001…ADR-013.
- Structural validation: `python pipeline/runner/pipeline.py validate` passes. Semantic approval is not
  verified by the runner.
- Do not edit `specifications/`, this file or `development/development-plan.json`; the runner fingerprints
  them and any edit stops execution until state is reconciled.
- Start only the next eligible feature when the Product Owner asks. Do not implement a feature merely
  because the baseline exists.
- Environment: no JDK/Maven/Docker/Playwright in the Cloud sandbox; Java, Compose and browser checks must
  run in the intended local development environment.
- Provenance: specialist stages are same-session role passes, not independent agents or reviews.
