# Baseline approval record — `marketplace-v2-baseline-2`

- Status: **APPROVED and FROZEN** — the Product Owner approved `marketplace-v2-baseline-2` on
  2026-12-13. Runner state is initialised once from this frozen baseline; no feature is implemented yet.
- Date prepared: 2026-12-13
- Previous baseline: `marketplace-v2-baseline-1` was approved and frozen on 2026-12-13. Its runner state is
  archived at `development/reports/state/marketplace-v2-baseline-1-state.json`; no feature was implemented.
- Requested by: Software PM after the Product Owner approved **Direction A — Refined Marketplace** on
  2026-12-13.
- Scope: design revision only. No business rule, API contract, database schema or feature acceptance ID is
  changed. The revision applies Direction A to the canonical UX artifacts and the UI foundation.

## What changed

| Artifact | Change |
|---|---|
| `specifications/ux-ui/design-system.md` | Direction A; `border-control`, `surface-sunken`, `surface-raised`, `rating-empty`; contrast table; tabular numerals; density rules |
| `specifications/ux-ui/design-tokens.json` | Version `1.1.0`; additive tokens; both themes |
| `specifications/ux-ui/component-library.md` | Adds `PasswordInput`, `SearchFilters`, `BidHistory`, `MessageBubble`, `MetricCard`, `Sparkline`; `border-control` rule; icon + text status |
| `specifications/ux-ui/interaction-patterns.md` | Responsive action-bar collision rules |
| `specifications/ux-ui/form-standards.md` | `border-control` and `PasswordInput` |
| `specifications/ux-ui/error-handling.md` | Error-map coverage enforcement |
| `specifications/ux-ui/accessibility.md` | Control-boundary contrast requirement |
| `specifications/ux-ui/responsive-design.md` | Sticky action-bar collision rules |
| `specifications/features/FEAT-002.md` | Foundation components, token-contrast and unmapped-error-code tests |
| `development/development-plan.json` | `baseline_id` = `marketplace-v2-baseline-2`; feature IDs, ACs and checks unchanged |
| Core documents | Baseline/status headers updated; content unchanged |

## What did not change

- 14 features (`FEAT-001`…`FEAT-014`), all `ready`.
- 142 acceptance criteria, 142 unique; 33 UX acceptance IDs.
- 46 executable plan checks.
- ADR-001…ADR-013.
- No new route, API operation, table or business rule.

## Approval signatures

| Role | Name | Decision | Date | Notes |
|---|---|---|---|---|
| Product Owner | Product Owner (user) | **APPROVED** | 2026-12-13 | Approved `marketplace-v2-baseline-2` as the new frozen baseline. |
| Software PM | OpenHands agent | prepared revision r2 | 2026-12-13 | Canonical UX artifacts updated; no runner state for baseline-2 |

## Approval procedure (completed)

1. Product Owner approved Direction A on 2026-12-13.
2. PM prepared revision r2 and ran `python pipeline/runner/pipeline.py validate` successfully.
3. PM ran `python pipeline/runner/pipeline.py init` once for `marketplace-v2-baseline-2`.
4. Development starts only when the Product Owner asks for the next eligible feature.

## Freeze rules after approval

- `baseline_id` becomes immutable; any further rule, token, component, acceptance-criterion or feature
  classification change requires a new change request, impact assessment and Product Owner approval.
- The runner fingerprints `development/development-plan.json`, `AGENTS.md`, every file under
  `specifications/`, `.agents/` and `pipeline/`; editing any of them after `init` stops execution.
- The coder may not edit specifications, the plan or acceptance criteria to make a feature pass.
