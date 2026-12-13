# FEAT-NNN — Feature name

- Baseline / revision:
- Specification status: blocked until reviewed
- Business owner / source references:
- Depends on (FEAT IDs):
- Requirement / RULE / NFR IDs:

## 1. Business objective and boundaries (BA)
Business value, scope, explicit exclusions, actors, authorization and ownership.

## 2. Functional requirements and workflows (BA)
Atomic FR IDs; triggers, preconditions, normal and alternate steps, failure paths, postconditions, states, input/output semantics, UI feedback if applicable.

## 3. Business rules and edge cases (BA)
Reference canonical rule IDs and describe application in this feature; validation, calculations, exceptions, examples, concurrency-sensitive business outcomes.

## 4. Acceptance criteria (BA)
Every AC ID has a concrete observable assertion, linked FR/RULE and positive/negative scenarios. Each AC must be listed in development-plan.json.

## 5. Architecture and interface contracts (Architect)
Components, ownership, interactions, API/event contracts, trust boundaries, failure behavior, cross-feature constraints and ADR references.

## 6. Persistence and migration (Database Expert)
Entities, schema delta, constraints, transactions, indexes, access patterns, migration order and recovery. Reference actual schema artifacts.

## 7. Implementation design (Tech Lead)
Verified or proposed paths, responsibilities, steps, dependencies, implementation boundaries and allowed local discretion.

## 8. Test plan and gates (Tech Lead / QA)
TEST IDs mapped to AC IDs, concrete inputs and expected results, negative and regression checks. List exact check IDs/argv from the plan and environmental prerequisites.

## 9. Definition of done
All acceptance criteria independently verified, required checks pass, no blocker/major findings, migrations and docs complete as applicable, no unauthorized spec/scope changes.

## 10. Open questions and review status (PM)
Affected IDs, owner, blocking impact, approval evidence, actual review provenance and unresolved risks. No placeholder content in ready specifications.

## 11. UX/UI specification (UX expert; required when ui_required=true)
- UI impact and `ux_acceptance_ids` (subset of all AC IDs; N/A with rationale for non-UI).
- Screen routes, actors, navigation, layout, hierarchy, copy, design-system component/token references, viewports.
- Forms, validation timing, safe error-code mapping, error placement, recovery, focus and preserved inputs.
- State matrix: initial/loading, empty/no-results, populated, success, field/global failure, permissions, retry/offline, destructive/unsaved changes as applicable.
- Accessibility semantics, keyboard, focus, contrast and reflow; locale/responsive behavior.
- Browser fixtures, scenario steps, expected rendered behavior and screenshot evidence (desktop/mobile); AC links. Include UX ACs in section 4 and plan.

## 12. Independent review gates
All features: Code Reviewer and QA Reviewer pass against same candidate. UI features: UX/UI Expert also passes actual browser + screenshot inspection, responsive, error handling, accessibility and console checks. Missing evidence blocks completion; changes invalidate all previous reviews. Critical/blocker/major findings require repair.
