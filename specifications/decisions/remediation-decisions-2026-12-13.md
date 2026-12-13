# Remediation decisions — 2026-12-13

- Baseline candidate: `marketplace-v2-baseline-4` (revision r5)
- Status: Product Owner decisions recorded; corrected package is a candidate pending final approval
- Previous approved baseline: `marketplace-v2-baseline-3` (historical)
- Scope: specification remediation only; no implementation and no feature completion

## Decisions

| ID | Decision | Affected artifacts |
|---|---|---|
| Q-024 | A listing has **at most one active order**. Cancelled and expired orders remain as history, and the listing may be sold again after an active order is cancelled or expires. | RULE-802, RULE-808, domain §2.10/INV-01, database DB-014/INV-01, FEAT-008 |
| Q-025 | On payment-window expiry, the order becomes `EXPIRED`. A fixed-price listing returns to `ACTIVE`; an auction listing becomes `EXPIRED`. | RULE-803, RULE-808, FEAT-008 AC-095/096 |
| Q-026 | `PENDING_DELETION` accounts may log in **only** to reach `POST /me/privacy/erasure/cancel` (and logout). Every other endpoint returns `403 MARKETPLACE_ACCOUNT_PENDING_DELETION`. | RULE-309, RULE-1303, FEAT-003, FEAT-013, API §14 |
| Q-027 | A principal without `SELLER` is created only by an explicit test fixture, never by a product flow. Registration continues to grant `SELLER`; `SELLER` is not administratively revoked. | FEAT-003 AC-029, FEAT-005 AC-051, RULE-401/402 |
| Q-028 | Email verification is deferred. Registration validates email syntax only; it does not require a verified email. Duplicate-email registration returns `409 MARKETPLACE_EMAIL_TAKEN` as an accepted POC trade-off. | RULE-301, RULE-307, RULE-703, FEAT-003 |
| Q-029 | Comments are soft-deleted only. A listing deletion must not hard-delete comments. | RULE-1403/1405, FEAT-014, schema `listing_comment` |
| Q-030 | Inquiry messages are soft-deleted on erasure without mutating the body. The message row remains for integrity/audit, but its content is not returned. | domain §2.13, database §7, FEAT-013, V008 |
| Q-031 | Ratings are immutable. The listing average is computed from all ratings; there is no “non-deleted rating” state. | RULE-811, domain §2.19, schema `order_rating` |
| Q-032 | Category administration belongs to FEAT-004. The `/admin` overview belongs to FEAT-004. The report-submission form belongs to FEAT-010. `/admin/privacy` belongs to FEAT-013. Moderation audit belongs to FEAT-010; system/privileged audit belongs to FEAT-012. | FEAT-004, FEAT-010, FEAT-012, FEAT-013, API, navigation |
| Q-033 | Add explicit AC-to-FR/RULE traceability, split broad ACs into deterministic assertions, and add the missing negative-path ACs identified in the PM inspection. | all features, plan, test mappings |

## Precedence

These decisions are the latest instructions for the corrected baseline. Older versions remain historical
records only. Where an older artifact contains an instruction still needed, it is carried forward into the
latest corrected artifact; conflicting older wording is not retained.
