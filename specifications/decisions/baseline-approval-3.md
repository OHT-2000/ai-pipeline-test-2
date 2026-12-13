# Baseline approval — `marketplace-v2-baseline-3`

- Baseline: `marketplace-v2-baseline-3`, specification package revision r3.
- Approval date: 2026-12-13.
- Approver: Product Owner. The approval was given in the working session with the words "I approve" and
  "I agree" after the PM presented the conflict analysis and proposed resolutions.
- Status: **APPROVED and FROZEN (historical)**. Superseded by the `marketplace-v2-baseline-4`
  remediation candidate, which is pending Product Owner approval.
- Previous baselines: `marketplace-v2-baseline-1` (2026-12-11) and `marketplace-v2-baseline-2` remain
  historical records; they are not implementation contracts.

## Approved scope

| Item | Approved value |
|---|---|
| Features | 14: FEAT-001 … FEAT-014, all `ready` |
| Acceptance criteria | 148, unique; 36 are UX acceptance IDs |
| Plan checks | 118 assigned check runs across 11 check IDs |
| Business rules | 101: RULE-101 … RULE-1408 |
| Functional requirements | 130: FR-101 … FR-1408 |
| Non-functional requirements | 18: NFR-001 … NFR-018 |
| Architecture decisions | 14: ADR-001 … ADR-014 |
| Migrations | 13: V001 … V013, forward-only |
| Deployment target | Local development POC with `docker compose up` (Q-009); no production scope |

## Approved decisions in this baseline

1. The 83 rule proposals presented to the Product Owner are approved. `business-rules.md` records each
   approval with the date and baseline.
2. The FEAT-002 frontend prerequisites are approved in ADR-014: Radix UI headless primitives, Lucide React
   icons, self-hosted `@fontsource/inter`, an external CSP-safe `theme-init.js`, and Playwright with axe.
3. The migration order is one schema-changing migration per feature, in feature order:
   V001 platform, V002 identity, V003 access control, V004 selling, V005 catalog, V006 orders/payments/
   ratings, V007 auction, V008 inquiries, V009 moderation, V010 banners, V011 comments, V012 telemetry,
   V013 privacy.
4. FEAT-006 is the base catalog read model. Auction detail belongs to FEAT-007 (AC-065); rating display
   and submission belong to FEAT-008 (AC-152); public comments belong to FEAT-014.
5. A listing has at most one active order, enforced by a partial unique index on `marketplace_order`
   (`DB-014`, `INV-01`).
6. Contact details are public only with the seller's explicit consent (`RULE-906`). Inquiries never expose
   email or phone.
7. GDPR retention values are confirmed policy: 30-day erasure grace, six-year pseudonymized financial
   records, 90-day logs, 24-month audit.
8. NFR-002 performance and NFR-011 backup/restore are non-gated POC targets. No acceptance criterion or
   check claims they are verified.

## Verification evidence

- `python pipeline/runner/pipeline.py validate` passes: 14 features, semantic approval is not verified by
  the runner.
- Every plan acceptance ID exists in its feature document and every feature acceptance ID exists in the
  plan: 148/148.
- Every acceptance criterion has a test mapping: 148/148.
- Every UX acceptance ID has a browser or UI test mapping and a UX gate: 36/36.
- Plan check IDs and feature check blocks agree for all 14 features.
- Feature priorities and dependencies are acyclic and ordered.
- `FR-109`, `FR-812` and `FR-1310` are defined and referenced; the orphan `AC-018` reference was replaced
  with `AC-029`/`AC-030`.
- `RULE-605`, `RULE-713`, `RULE-811` and `NFR-014` have explicit references.
- DB references, API error codes and the error-code catalogue were checked before approval.

## Provenance and limits

- All specialist stages in this package are **same-session role passes**, not independent agents. This is
  recorded in `development/reports/handoffs.md`; the approval does not claim independent review.
- No application code was implemented and no feature was marked complete by this approval.
- The Cloud sandbox has no JDK, Maven, Node or Docker. No check was executed here.
- Implementation starts only when the Product Owner requests the next eligible feature. The approved
  baseline, acceptance criteria and test mappings are not edited to make a feature pass.
