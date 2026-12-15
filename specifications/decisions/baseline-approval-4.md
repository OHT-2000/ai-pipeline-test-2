# Baseline approval — `marketplace-v2-baseline-4`

- Baseline: `marketplace-v2-baseline-4`, specification package revision r5.
- Status: **APPROVED and FROZEN** for development, limited to the reviewed scope and explicitly ready
  features below.
- Approval date: 2026-12-13.
- Approver: Product Owner.
- Approval provenance: the Product Owner confirmed the latest revision and baseline in the working
  session after the PM identified the unresolved `[BASELINE_ID]` placeholder and the plan/feature
  check-command drift. The approval wording was: “1. the latest revision and baseline 2. You may”.
- Supersedes: `marketplace-v2-baseline-3` (approved and frozen 2026-12-13; now historical).
- Requested by: Software PM, after the baseline-3 remediation inspection.
- Scope: specification package only. No implementation, no deployment and no feature completion.

## Approved scope

| Item | Approved value |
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

## Approved corrections made before approval

1. `development/development-plan.json` `frontend-tests` commands for FEAT-002, FEAT-003 and FEAT-004 were
   aligned with their feature check blocks, so the trusted plan commands cover the documented test paths.
2. `Q-033` was corrected from the stale “186-row matrix” wording to the actual 214-row traceability matrix.
3. The approval status was recorded here, in `AGENTS.md` and in
   `specifications/decisions/open-questions.md`.

No business rule, functional requirement, acceptance criterion or test mapping was changed by these
corrections.

## Approved revision and fingerprint

- Approved revision: **r5**.
- Review base: Git commit `8176658` (`Merge pull request #2 from OHT-2000/baseline-2-refined-marketplace`).
- The canonical SHA-256 fingerprint of the approved working tree is recorded in
  `development/reports/handoffs.md` under “BASELINE-4 approved and frozen”. It is kept outside
  `specifications/` so the fingerprint is not self-referential.
- The approval covers the working tree at that fingerprint. Any later edit to `specifications/`,
  `AGENTS.md`, `development/development-plan.json`, `.agents/` or `pipeline/` requires reconciliation and
  a new approval.

## Verification evidence

- `python pipeline/runner/pipeline.py validate` passes: 14 features; semantic approval is not verified by
  the runner.
- Every plan acceptance ID exists in its feature and every feature AC exists in the plan: 214/214.
- Every acceptance criterion has a test mapping: 214/214.
- Every UX acceptance ID has a UI test mapping and a UX gate: 43/43.
- Plan check IDs and trusted `argv` commands agree with the feature check blocks for all 14 features.
- Feature priorities and dependencies are acyclic and ordered.
- Traceability matrix: 214 rows; no dangling FR/RULE/NFR/ADR link; no uncovered FR or RULE. Retired AC
  identifiers are listed in the matrix header and are not counted as missing coverage.
- Error-code catalogue: 54 defined, 54 used.
- No duplicate AC or TEST IDs.

## Known blockers and limits

- JDK 21 and Maven are absent in this Cloud sandbox, so backend, dependency-check and compose checks
  cannot run here. Docker and Node are available.
- `development/development-state.json` still fingerprints baseline-3 and was not reset by this approval.
  Re-initialize it only when development is explicitly requested; do not hand-edit it.
- All specialist stages are same-session role passes, not independent agents
  (`development/reports/handoffs.md`). This approval does not claim independent review.
- No application code was implemented and no feature was marked complete by this approval.

## Required next action

1. The Product Owner requests the next eligible feature.
2. Re-initialize `development/development-state.json` for `marketplace-v2-baseline-4` at the approved
   fingerprint before runner execution.
3. Implement one feature at a time through the approved checks and independent review gates.

## Provenance and limits

- Approval was given by the Product Owner in the working session; it is not an independent review.
- The approved baseline, acceptance criteria and test mappings are not edited to make a feature pass.
- The previous baseline `marketplace-v2-baseline-3` remains the historical approved baseline.


## Amendment 1 — revision r6 (2026-12-15)

- Baseline: `marketplace-v2-baseline-4`, specification package revision r6.
- Status: **APPROVED and FROZEN**.
- Approval date: 2026-12-15.
- Approver: Product Owner.
- Approval wording: “Recommended — approve a baseline change moving DB-007/category into V003/FEAT-004,
  and remove it from FEAT-005 V004. Then the current implementation is correct; rerun the three reviews.”
- Trigger: the independent FEAT-004 code review found CR-001, a conflict between Q-032 (category
  administration belongs to FEAT-004) and the r5 migration plan (DB-007 assigned to FEAT-005/V004).

### Change

| Artifact | r5 | r6 |
|---|---|---|
| `database.md` DB-007 owner | FEAT-005 | FEAT-004 |
| `V003__access_control.sql` | `user_role` indexes only | `category` (DB-007) plus `user_role` indexes |
| `V004__selling.sql` | `category` table plus seed | `category` seed only; table already created by V003 |
| FEAT-004 §6 | no category table | owns `category` creation in V003 |
| FEAT-005 §6 | creates `category` | seeds `category`, creates listings/media |

No acceptance criterion, test mapping, business rule, functional requirement or plan check changed.
The existing FEAT-004 candidate `0962bb8` already matches r6 and does not need a code change.

### Reconciliation

- The baseline fingerprint changes; `development/native-progress.json` records the r6 fingerprint.
- `development/development-state.json` must not be hand-edited. Reconcile or re-initialize it before
  runner execution; native development records its own state in `development/native-progress.json`.
- FEAT-004 code, QA and UX reviews must be rerun against r6 before the gate can pass.


## Amendment 2 — revision r7 (2026-12-15)

- Baseline: `marketplace-v2-baseline-4`, specification package revision r7.
- Status: **APPROVED and FROZEN**.
- Approval date: 2026-12-15.
- Approver: Product Owner.
- Approval wording: “Move DB-012 auction creation to FEAT-005/V004; FEAT-007/V007 adds the bid table,
  high-bid FK, triggers and close logic. Add PATCH /listings/{id}/images/{imageId} with {position} for
  image reordering.”
- Trigger: FEAT-005 requires auction terms at draft create/update and requires image reordering, but r6
  assigned `auction` creation to FEAT-007/V007 and had no reorder endpoint.

### Change

| Artifact | r6 | r7 |
|---|---|---|
| `database.md` DB-012 owner | FEAT-007 | FEAT-005/007 |
| `V004__selling.sql` | no auction table | creates `auction` (DB-012) with terms/window checks |
| `V007__auction.sql` | creates `auction` and `bid` | creates `bid`, high-bid FK and triggers; uses the V004 table |
| FEAT-005 §6 | no auction table | owns `auction` creation in V004 |
| FEAT-007 §6 | creates `auction` | adds bidding lifecycle to the existing table |
| API §6 | no reorder endpoint | adds `PATCH /listings/{id}/images/{imageId}` `{position}` |

No acceptance criterion, business rule, functional requirement or plan check changed.

### Reconciliation

- The baseline fingerprint changes; `development/native-progress.json` records the r7 fingerprint.
- FEAT-005 implementation and all independent reviews must use r7.
