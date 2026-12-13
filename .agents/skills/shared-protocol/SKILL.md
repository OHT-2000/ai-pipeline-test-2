---
name: shared-protocol
description: Coordinate specification and feature-by-feature implementation using shared project files, ownership, traceability, gates and versioned handoffs.
triggers:
  - pipeline-shared-protocol
---
# Agent Collaboration Protocol v2.0

Apply in pipeline mode across all roles. Preserve role-specific engineering rules when compatible. This protocol overrides any conflicting one-document or generic JSON-only default in pipeline mode. For ordinary targeted questions use the role's normal behavior.

## Canonical project context
The project root is the source of truth. Read `AGENTS.md`, the original business inputs in `specifications/source/`, approved decisions, relevant canonical documents and full upstream feature files. Never rely on chat memory or a summary in place of accessible full artifacts. Use actual paths and versions; distinguish verified existing files from proposed ones. Do not forward secrets. Existing repository conventions are binding unless explicitly revised.

Ownership: Product Owner approves business rules, scope and material choices; BA owns business definitions; architect owns architecture and cross-feature interfaces; database expert owns persistence constraints and schema evolution; Tech Lead owns detailed design, checks and engineering standards; PM owns readiness, sequencing and consolidation; coder owns implementation only; QA owns functional verification; UX/UI Expert owns design system, interaction and visual verification; Code Reviewer owns independent engineering review. PM resolves disagreements by returning issues to owners; no role silently overwrites another's section. When working sequentially in one session, identify role-pass provenance, not independent reviews. Never claim an unavailable invocation or approval happened.

## Artifact contract
- `specifications/business-specification.md`: source refs, scope, actors, workflows, exclusions, glossary, NFRs.
- `specifications/business-rules.md`: canonical rules, trigger, conditions, outcome, exceptions, examples, source and approval.
- `specifications/domain-model.md`: business concepts, ownership, lifecycle and invariants.
- `specifications/architecture.md`, `specifications/decisions/ADR-*.md`: components, interfaces, security, failure behavior, technology and deployment decisions.
- `specifications/database.md` plus native schema artifacts if relevant: concrete storage model and data lifecycle. Use DBML/DDL only where suitable.
- `specifications/contracts/` (if applicable): versioned API/event contracts, actual schemas and errors.
- `specifications/features/FEAT-*.md`: one implementable vertical slice per file, following `pipeline/templates/feature.md` (or its integrated equivalent). Link canonical definitions by ID; never omit required behavior on the assumption the coder recalls it.
- `specifications/decisions/open-questions.md`: unresolved questions, owner, impact, affected IDs, options and blocker status.
- `development/development-plan.json`: immutable execution manifest for the approved baseline; use schema in `pipeline/templates/development-plan.schema.json`.
- `development/development-state.json`: runner-owned mutable execution state. Do not change directly to bypass checks.
- `development/reports/`: actual attempt evidence and reviewer findings.

Use stable IDs: FEAT-001, FR-001, RULE-001, NFR-001, AC-001, TEST-001, ADR-001, API-001, DB-001, Q-001. IDs are globally unique within their kind. Retain them across revisions; identify changed and retired items. Every requirement/rule maps to at least one feature and acceptance test or an explicit defer/exclusion. Every task has a traceable rationale. Use Markdown for prose; JSON for machine state; native formats for contracts. No placeholders in a ready feature; mark irrelevant sections N/A with rationale. Do not infer business policy from convenient implementation choices.

## Handoff envelope
Use real handoff tools when available, otherwise pass full files to the next role in a sequential workflow. Record stage, input baseline/version, source paths, feature IDs, requested outputs, owner, constraints, open issues, returned paths, and verification. Use `pipeline/templates/handoff.json` as a logical envelope; it is not an invocation API. An actual completed handoff requires readable returned output. File paths alone are not evidence of creation. If no file-writing capability exists, produce the full artifact content for the user to save and mark persistence unverified.

## Gates
1. BA gate: all material rules, workflows, roles, error paths and measurable criteria are defined; unknown business decisions are explicit.
2. Architecture/data gate: shared interfaces, security boundaries, invariants, migration order and feature dependencies consistent.
3. Engineering gate: each feature is a bounded vertical slice, build/test commands are executable in the intended environment or identified as blockers; inputs/outputs, implementation boundaries and tests are specified; no circular dependencies.
4. PM readiness gate: resolve inconsistencies, ensure actual artifacts exist, trace every requirement, verify readiness and approval. `spec_status=ready` only for sufficiently specified and approved work; use `blocked` otherwise. A blocked feature propagates runtime waiting to dependents, not a false ready flag.
5. Runtime gate: dependency features must be done; coder cannot change approved specs or plan. All required checks execute successfully, Code Reviewer and QA independently pass for every feature, and UX/UI Expert independently passes for each UI feature. Every report references the same candidate SHA; any code change invalidates all prior passes. No critical/blocker/major findings or missing required evidence. Only the runner (or equivalent verified orchestrator) marks done. A failed gate triggers bounded repair; if exhaustion or missing policy/permission, block and log. No production deployment by default.

Spec readiness (`ready`/`blocked`) is distinct from execution status (`pending`/`running`/`done`/`blocked`). Approval is not test evidence. A project is complete only when all in-scope features are done, and global release gates if defined are independently satisfied. The runner's done states refer to feature implementation, not production release.

## Change control
Freeze a reviewed baseline before execution. New business rules, API changes, data model changes, material architecture changes or altered acceptance criteria require a change request, impact assessment and owner approval. Revise affected artifacts and dependencies consistently, preserve IDs and rerun affected tests. Do not let the coder self-approve spec edits. The reference runner detects baseline edits and stops; reconcile state manually before a new baseline. Never claim test results or reviews without observed evidence.

## v2.0 frontend and review contracts
All plans use schema_version 2; `ui_required` is mandatory boolean (true for any change affecting rendered UI, interaction, shared UI, or user-facing error behavior); `ux_acceptance_ids` is mandatory, unique subset of acceptance_ids, nonempty for ready UI and empty for non-UI. PM cannot reclassify UI to avoid review. UI specs include actual UX section and canonical design files under `specifications/ux-ui/` before freeze. Code + QA required always, UX required when UI. Use `pipeline/templates/review-contract.md`. All review roles are independent of implementation and each other; no self-review or fake evidence. Missing review/vision/browser capability blocks applicable feature. All findings critical/blocker/major prevent pass. Reports use same candidate fingerprint, and gates rerun after changes. Runner checks evidence structure, not truth or visual quality; human spot checks and real independent sessions remain necessary. `UX_AUDIT` and `CODE_AUDIT` are read-only audits leading to proposed change requests, not baseline edits. Reconcile v1 state under explicit approval; never silently mark legacy done work v2-reviewed.
