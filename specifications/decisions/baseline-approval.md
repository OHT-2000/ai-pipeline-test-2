# Baseline approval record — `marketplace-v2-baseline-1`

- Status: **APPROVED and FROZEN** — the Product Owner approved `marketplace-v2-baseline-1` on
  2026-12-13. Runner state is initialised once from this frozen baseline; no feature is implemented yet.
- Package revision: r1 (2026-12-13) — v2 UX design system, explicit UI classification, UX acceptance
  criteria and browser/visual review gates added to the previously approved business and architecture
  content; commit `ab032a7` addendum applied (multiple images with thumbnails/full-size on click,
  human-readable/DRY/composition/interface-based DI).
- Requested by: Software PM (same-session role passes; see `development/reports/handoffs.md`).
- Scope of approval: the specification package, its freeze and one runner `init`. Approval does **not**
  authorise implementation of a feature, deployment or any change to the source brief; each feature starts
  only when the Product Owner asks for the next eligible feature.
- Historical basis: `baseline-1` was approved and frozen on 2026-12-11 and remains available on branch
  `v1.1-implementation`. It is not the baseline for this repository.
- Superseded by `marketplace-v2-baseline-2`, then `marketplace-v2-baseline-3` (both approved
  2026-12-13), and now by the `marketplace-v2-baseline-4` candidate pending approval; this record remains
  the historical baseline-1 approval.

## What this package contains

| Item | Count / path |
|---|---|
| Features | 14 (`FEAT-001`…`FEAT-014`) |
| Business rules | RULE-101…RULE-1408 |
| Original acceptance criteria carried forward | 100 (`AC-001`…`AC-147`, non-contiguous) |
| New v2 acceptance criteria (business + UX) | 42 |
| UX acceptance IDs across features | 33 (including `FEAT-002`…`FEAT-014`) |
| Total acceptance criteria | 142 |
| UX design artifacts | 9 files under `specifications/ux-ui/` |
| Plan checks | 46 executable argv checks |
| Architecture decisions | ADR-001…ADR-013 |
| Source input | `SRC-1` — `specifications/source/marketplace-requirements-v1.md` (historical brief); `SRC-2` — `specifications/source/marketplace-requirements-v2-draft.md` plus commit `ab032a7` addendum (current brief) |

## Decisions carried forward and re-approved

The Product Owner decisions Q-001…Q-009 recorded in `open-questions.md` were taken for `baseline-1` and
are carried forward unchanged. The approval below re-confirms them for `marketplace-v2-baseline-1`.

| Question | Carried decision | Reflected in |
|---|---|---|
| Q-001 selling model | Seller chooses **auction or fixed price** per listing | FEAT-005, FEAT-007, RULE-502/503 |
| Q-002 anonymous capability | **Browse and view detail only**; account required to bid, buy, contact | FEAT-006 AC-064, FEAT-007 AC-074, FEAT-009 |
| Q-003 simulated payment | **Deterministic capture, double-entry ledger, fee 0, no refunds, no wallets** | FEAT-008, RULE-801…RULE-809, ADR-007 |
| Q-004 moderation | **Post-moderation**; hide/restore listings, suspend users | FEAT-010, RULE-1001…RULE-1007, ADR-009 |
| Q-005 GDPR | **30-day grace → anonymize; 6-year pseudonymized financial records; 90-day logs; 24-month audit** | FEAT-013, RULE-1303, RULE-1204 |
| Q-006 contact details | **Email/phone visible only when the seller agrees to share contact data** | RULE-602, RULE-902, RULE-906, FEAT-003 AC-028, FEAT-006 AC-067, FEAT-009 AC-105/106 |
| Q-007 authentication | **Email + password only**; verification and admin MFA deferred | FEAT-003, ADR-004 |
| Q-008 banners | **Admin CRUD, 3 slots, scheduling, aggregated impressions/clicks, no cookies/identifiers** | FEAT-011, FEAT-012 |
| Q-009 environment | **Development POC pulled to a local environment**; checks run there | architecture §8, NFR-011 deferred |

### Product Owner decisions taken 2026-12-13 (v2)

These answers close the material SRC-2 policy questions. They are confirmed for
`marketplace-v2-baseline-1` and covered by the approval below.

| Question | Decision | Reflected in |
|---|---|---|
| Q-010 legal/EULA | **No legal entity, address or imprint page in the POC**; registration requires a boolean EULA/terms acceptance; legal text and version supplied later; privacy consent remains separate under RULE-308 | FEAT-003 FR-301/FR-311, RULE-308 |
| Q-011 professional sellers | **Single account type**; no company profile, VAT ID or organisation account | FEAT-003, FEAT-005, FEAT-008, FEAT-013 |
| Q-012 proxy bidding | **Manual bidding only**; proxy/automatic, sealed-bid and anti-sniping excluded | FEAT-007, RULE-701…RULE-710 |
| Q-014 observability | **Prometheus + Grafana in Docker Compose** with one simple overview dashboard; raw metrics retained 15 days; aggregated business metrics 24 months; no alerting or log aggregation | FEAT-012, FEAT-001, ADR-013 |
| Q-015 contact sharing | **Account-level** seller consent, default off, revocable and audited; no per-listing override | FEAT-003 AC-028, FEAT-006 AC-067, FEAT-009, FEAT-013, RULE-906 |
| Q-016 ratings | **One 1–5 star rating per completed order, buyer only, no free text**; average and count on the listing; no seller reputation | FEAT-006 AC-152, FEAT-008 AC-150/151, FEAT-013, RULE-810/811, DB-028 |
| Q-017 comments | **Public plain text 1–1000 chars; author soft delete; moderator soft delete with reason and audit; 20/h/user; 24-month retention** | FEAT-014 AC-154…160, FEAT-010, FEAT-013, RULE-1401…1408, DB-029 |
| Q-018 image storage | **Local `MEDIA_ROOT` Docker volume** with relative paths in the database; no S3/MinIO | FEAT-005, FEAT-011, RULE-510, ADR-005 |
| Q-019 live bids | **Anonymous SSE** with `bid`/`closed` events and 15 s polling fallback; REST authoritative | FEAT-007, ADR-011 |
| Q-020 seller role | **Registration grants `SELLER`**; only `SELLER` may create or publish; admins do not grant or revoke `SELLER` | FEAT-003 AC-029, FEAT-004, FEAT-005 AC-051, RULE-513 |
| Q-021 banner cap | **Aggregate anonymous total-click cap** (`maxClicks`, null = no cap); no user identifier, cookie, fingerprint or per-user deduplication; once reached the banner stops serving and clicks return `404` | FEAT-011 AC-128, RULE-1107 |
| Q-022 ban semantics | **Ban = indefinite suspension**, reversible by moderator/admin; sessions revoked, listings hidden, open auctions cancelled; no timed expiry | FEAT-010 AC-114/116, RULE-1003/404 |
| Q-023 image policy | **Maximum 8 images, one primary, seller may reorder and change primary**, thumbnails switch the inline image and full-size opens only on click | FEAT-005 AC-052, FEAT-006 AC-068, RULE-510, DB-009/010 |

The remaining assumptions A-01…A-18 (`assumptions.md`) are proposed defaults. Approving this baseline
confirms them unless explicitly overridden. A-11, A-13, A-14, A-16, A-17 and A-18 are already confirmed
by Q-018, Q-015, Q-020, Q-016, Q-021 and Q-017.

## What approval means

Approving `marketplace-v2-baseline-1` confirms that:

1. The scope and exclusions in `business-specification.md` §2 match the Product Owner's intent.
2. The business rules RULE-101…RULE-1408 are the intended marketplace policy.
3. The architecture decisions ADR-001…ADR-013 are acceptable technical direction for a POC.
4. The retention and privacy behaviour in RULE-1301…RULE-1308 is legally acceptable.
5. The 14 features, their dependencies, the original 100 acceptance criteria and the 42 new v2 acceptance criteria (33 of them UX) are the agreed delivery slices.
6. The UX design system, navigation, component library, interaction patterns, form standards, error
   handling, accessibility and responsive specifications in `specifications/ux-ui/` are the approved
   visual and interaction direction.
7. Every UI feature is explicitly classified with `ui_required = true` and has UX acceptance IDs.
8. Development may begin feature by feature, in plan order, only after the baseline is frozen and runner
   state is initialised.

Approval does not assert that any test passed, that any check ran, or that code exists.

## Environment caveat

The current Cloud sandbox has Python 3.13 and Node 24, but **no JDK, Maven, PostgreSQL, Docker daemon or
Playwright**. The Java/PostgreSQL/Compose checks in the plan are executable only in the intended local
development environment (Q-009). The browser tool and Chromium are available for visual review, but
Playwright-based checks are unverified. This caveat does not change the specification; it blocks execution
until an approved environment is available.

## Approval procedure

1. Product Owner reviews the package and records approval in the signature table below.
2. PM freezes the baseline, runs `python pipeline/runner/pipeline.py validate`, then
   `python pipeline/runner/pipeline.py init` (creates runner-owned state; do not run twice).
3. Development starts with the lowest-priority eligible feature, one feature per session, with separate
   Code Reviewer, QA Reviewer and (for UI features) UX/UI Expert sessions on the same candidate.
4. No feature may be marked done by a coder or by the PM; only the runner or the verified native
   coordinator records completion.

## Approval signatures

| Role | Name | Decision | Date | Notes |
|---|---|---|---|---|
| Product Owner | Product Owner (user) | **APPROVED** | 2026-12-13 | Approved in conversation; `marketplace-v2-baseline-1` frozen. |
| Software PM | OpenHands agent | recorded approval | 2026-12-13 | Package validated; runner state initialised once from the frozen baseline; no feature implemented. |

## Freeze rules after approval

- `baseline_id` becomes immutable; any change to a rule, contract, schema, UX token, acceptance criterion
  or feature classification requires a change request, impact assessment and Product Owner approval, then a
  new baseline id.
- The runner fingerprints `development/development-plan.json`, `AGENTS.md`, every file under
  `specifications/`, `.agents/` and `pipeline/`; editing any of them after `init` stops execution.
- The coder may not edit specifications, the plan or acceptance criteria to make a feature pass.
