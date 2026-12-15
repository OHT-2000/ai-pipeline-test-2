# Open questions and decisions

Baseline `marketplace-v2-baseline-4`, revision r6 (approved and frozen 2026-12-15; r5 approved 2026-12-13).
Owner of business decisions: Product Owner.
Status legend: `open` (no answer), `answered` (decision recorded), `deferred` (explicitly postponed).

The decisions below were taken by the Product Owner for `baseline-1` on 2026-12-11 and carried forward.
The v2 work added Q-010…Q-023. The remediation review added Q-024…Q-033. All decisions are answered; no
open question remains.

## Decisions taken by the Product Owner (2026-12-11)

| ID | Question | Decision | Affected | Status |
|---|---|---|---|---|
| Q-001 | What selling model must baseline 1 support? | **The seller chooses per listing: auction or fixed price.** Auction sub-parameters (optional reserve, optional buy-now, minimum increment, 1 h–30 days, no auto-extension, bids final) were approved as defaults A-09 in baseline-3 unless overridden. | FEAT-005, FEAT-007, FEAT-008 | answered |
| Q-002 | What may an anonymous buyer do? | **Browse and view detail only.** An account is required to bid, buy or contact a seller. | FEAT-006, FEAT-007, FEAT-008, FEAT-009 | answered |
| Q-003 | What does "mimics the monetary transactions" mean, and are fees charged? | **Deterministic internal capture that always succeeds, double-entry ledger, fee 0, no refunds, no wallets.** | FEAT-008, FEAT-013 | answered |
| Q-004 | Which moderation model applies? | **Post-moderation**: listings publish immediately, moderators act on reports, hide/restore listings and suspend users. | FEAT-005, FEAT-010 | answered |
| Q-005 | What retention periods and erasure semantics apply under GDPR? | **30-day grace then anonymize; financial records pseudonymized for 6 years; logs 90 days; audit 24 months.** | FEAT-013, FEAT-012, FEAT-008 | answered |
| Q-006 | How are seller contact details exposed? | **Email and phone are visible, but only when the seller agrees to share contact data.** Sharing is an explicit seller consent, revocable, and never implied by publishing a listing. | FEAT-003, FEAT-006, FEAT-009, FEAT-013 | answered |
| Q-007 | What authentication assurance is required in baseline 1? | **Email + password only**; email verification and admin MFA are deferred. | FEAT-003, FEAT-007 | answered |
| Q-008 | What is the banner module's scope and measurement? | **Admin CRUD, 3 slots, scheduling, aggregated impressions/clicks, no cookies or identifiers.** | FEAT-011, FEAT-012 | answered |
| Q-009 | Which environment runs the approved checks? | **This is a development POC. The code is pulled into a local environment and run there**, so checks execute on the developer's machine with JDK 21, Maven, Docker and Node. Production operational NFRs (backup/RPO/RTO, HA, TLS termination) are out of POC scope. | all features | answered |

## Consequence of Q-006 on the specification

Q-006 was answered differently from the recommendation. The contact model is therefore revised in
revision r3:

- A seller controls sharing through an explicit consent on their profile (`contactSharingEnabled`, default
  **off**, revocable at any time, recorded in `consent_record` as `CONTACT_SHARING` with a timestamp).
- When sharing is **on**, the public listing detail returns the seller's email and phone to any visitor,
  because that is what the seller agreed to.
- When sharing is **off**, only display name and city are exposed, and buyers use inquiry threads.
- After an order reaches `PAID`, the counterparty always sees the other party's email and phone for
  fulfilment, independent of the public sharing consent.
- Inquiry threads never echo contact details; they remain the private channel.

See RULE-602, RULE-902, RULE-906, RULE-1301, FEAT-003 (AC-028), FEAT-006 (AC-067) and FEAT-009 (AC-106).

## Non-blocking clarifications

| ID | Question | Current treatment | Status |
|---|---|---|---|
| Q-010 | Is a legal entity/address/imprint required on the site? | No legal entity, address or imprint page in the POC. Registration shows a mandatory boolean EULA/terms acceptance; the actual EULA text and document version are supplied later by the legal team and are not authored in this repository. Privacy consent remains a separate mandatory acceptance under RULE-308 unless legal advises combining them. | FEAT-003, FEAT-013 | answered 2026-12-13 |
| Q-011 | Are professional sellers (company accounts) required? | **No.** A single account type covers private and professional sellers; no company profile, VAT ID or organisation account in baseline 1. | FEAT-003, FEAT-005, FEAT-008, FEAT-013 | answered 2026-12-13 |
| Q-012 | Should auctions support proxy/automatic bidding? | **No.** Manual bidding only in baseline 1; proxy/automatic bidding, sealed bids and anti-sniping extension are excluded. | FEAT-005, FEAT-007 | answered 2026-12-13 |
| Q-013 | Is a seller rating/reputation signal required? | **Product ratings are in scope per SRC-2 (one 1–5 star score per completed order); seller reputation remains out of scope.** | FEAT-006, FEAT-008, FEAT-013 | answered |
| Q-014 | Which observability backend (Prometheus/Grafana) is available? | **Prometheus + Grafana in Docker Compose**, with one simple "Marketplace overview" dashboard. Prometheus scrapes `/actuator/prometheus` every 15 s and retains raw metrics for 15 days; aggregated business metrics stay in `metric_daily` for 24 months. No alerting, Loki/Tempo or hosted APM. | FEAT-012, FEAT-001 | answered 2026-12-13 |
| Q-015 | Is contact sharing per account or per listing? | **Per account** for baseline 1 (A-13); per-listing granularity is out of scope and can be added later without a schema rewrite. | FEAT-003, FEAT-006, FEAT-009, FEAT-013 | answered 2026-12-13 |

## Decisions introduced by SRC-2

Q-010, Q-011, Q-012, Q-014, Q-015, Q-016, Q-017, Q-018, Q-019, Q-020, Q-021, Q-022 and Q-023 were
answered by the Product Owner on 2026-12-13. No SRC-2 question remains proposed.

| ID | Question | Decision | Affected | Status |
|---|---|---|---|---|
| Q-016 | How is a product rating defined? | One 1–5 star score per completed order, buyer only, no free text; listing shows average and count; no seller reputation. | FEAT-006, FEAT-008, FEAT-013 | answered 2026-12-13 (D1-A) |
| Q-017 | What are the comment rules? | Public plain-text comments on visible listings; 1–1000 chars; author edit within 15 minutes with a version check; author soft delete; moderator soft delete with reason and audit; 20/h/user limit; 24-month retention. | FEAT-014, FEAT-010, FEAT-013 | answered 2026-12-13 (D2-A; edit window added 2026-12-13) |
| Q-018 | Where are images stored? | **Local `MEDIA_ROOT` volume**; server-generated relative path in `media_upload.storage_path`; no S3/MinIO. | FEAT-005, FEAT-011 | answered 2026-12-13 |
| Q-019 | How are live bids delivered? | **Anonymous SSE stream** with `bid`/`closed` events and a 15 s polling fallback; REST remains authoritative. | FEAT-007 | answered 2026-12-13 |
| Q-020 | How is the seller role granted? | Registration grants `SELLER`; only `SELLER` may create or publish listings; admins do not grant or revoke `SELLER`. | FEAT-003, FEAT-004, FEAT-005 | answered 2026-12-13 (D3-A) |
| Q-021 | Is there a banner click cap? | Optional **aggregate total-click** cap per banner (`maxClicks`, null = no cap). Each anonymous click increments the banner counter; no user identifier, cookie, fingerprint or per-user deduplication is stored. Once total clicks reach the cap, the banner stops serving and clicks return `404`. | FEAT-011 | answered 2026-12-13 |
| Q-022 | What does "ban users" mean? | Ban is an **indefinite suspension**, reversible by a moderator or admin; sessions are revoked, active listings hidden and open auctions cancelled. No timed expiry or strike system in baseline 1. | FEAT-010, FEAT-003, FEAT-005, FEAT-007 | answered 2026-12-13 (D4-A) |
| Q-023 | How many images and how is the primary chosen? | Maximum 8 images per listing; one primary; the seller may reorder and change the primary; first image is primary by default; thumbnails switch the inline image and full-size opens only on click. | FEAT-005, FEAT-006 | answered 2026-12-13 (D5-A) |
| Q-024 | Is an order unique per listing forever, or only while active? | **At most one active order per listing.** Cancelled/expired orders remain historical and do not block resale. | FEAT-008, FEAT-007, DB | answered 2026-12-13 |
| Q-025 | What listing state results from unpaid-order expiry? | Order → `EXPIRED`; fixed-price listing → `ACTIVE`; auction listing → `EXPIRED`. | FEAT-008, RULE-803 | answered 2026-12-13 |
| Q-026 | How can a `PENDING_DELETION` account cancel erasure? | Login is allowed only for the cancellation flow; a restricted token permits `POST /me/privacy/erasure/cancel` and logout; all other endpoints return `403`. | FEAT-003, FEAT-013 | answered 2026-12-13 |
| Q-027 | How is a user without `SELLER` created? | Only by an explicit test fixture; no product flow creates or administratively revokes `SELLER`. | FEAT-003, FEAT-005 | answered 2026-12-13 |
| Q-028 | Is email verification required? | No. Registration validates email syntax only; duplicate email returns `409` as an accepted POC trade-off. | FEAT-003, FEAT-007 | answered 2026-12-13 |
| Q-029 | Can comments be hard-deleted? | No. Comments are soft-deleted only; listing deletion must not cascade-delete comments. | FEAT-014, DB | answered 2026-12-13 |
| Q-030 | How are inquiry messages erased? | Soft-delete without mutating the body; content is no longer returned. | FEAT-009, FEAT-013 | answered 2026-12-13 |
| Q-031 | Can ratings be deleted or moderated away? | No. Ratings are immutable; the average uses all ratings. | FEAT-008 | answered 2026-12-13 |
| Q-032 | Who owns the remaining admin surfaces? | Category admin and `/admin` overview → FEAT-004; report form → FEAT-010; `/admin/privacy` → FEAT-013; moderation audit → FEAT-010; system audit → FEAT-012. | FEAT-004/010/012/013 | answered 2026-12-13 |
| Q-033 | How is traceability and missing coverage remediated? | Add AC→FR/RULE links (delivered as the 214-row matrix in `specifications/traceability.md`), split broad ACs into deterministic assertions, and add the missing negative-path ACs. | all features | answered 2026-12-13 |

## Resolution log

| Date | Question | Decision owner | Decision | Artifacts revised |
|---|---|---|---|---|
| 2026-12-11 | Q-001…Q-009 | Product Owner | as recorded in the table above | `business-rules.md` (RULE-602, RULE-902, RULE-906, RULE-1301), `business-specification.md` §2–4, §8, `domain-model.md` §2.1–2.3, `database.md`, `database/schema.sql`, `contracts/api-v1.md` §1, §3, §7, `features/FEAT-003,006,009,013`, `development/development-plan.json`, `decisions/baseline-approval.md`, `development/README.md` |
| 2026-12-13 | Q-010…Q-023 | Product Owner | Boolean EULA/terms acceptance with separate privacy consent, single account type, manual bidding only, Prometheus+Grafana overview with 15-day raw metrics, account-level contact sharing, D1-A ratings, D2-A comments with 24-month retention, local media volume, SSE live bids, D3-A automatic seller, aggregate anonymous banner click cap, D4-A indefinite reversible ban, D5-A max 8 images with primary and reorder | `business-rules.md` RULE-308/510/513/810/811/1003/1107/1401…1408, `features/FEAT-003,004,005,006,008,010,011,014`, `decisions/assumptions.md`, `decisions/baseline-approval.md`, `development/development-plan.json` |
| 2026-12-13 | Q-024…Q-033 | Product Owner | Active-order resale policy, expiry state split, PENDING_DELETION cancellation exception, test-only no-SELLER fixture, deferred email verification, soft-delete comments/inquiries, immutable ratings, admin surface ownership, traceability remediation | `business-rules.md`, `domain-model.md`, `database.md`, `schema.sql`, `migrations.md`, `contracts/api-v1.md`, `features/FEAT-003…014`, `ux-ui/navigation.md`, `development/development-plan.json` |

## Remaining conditions

No blocking question remains. `marketplace-v2-baseline-4` revision r6 is approved and frozen for
development within its reviewed scope; it carries forward assumptions A-01…A-18 and the v2 UX design
system and UI classification. The previous `marketplace-v2-baseline-3` remains the historical approved
baseline. Development starts only when the Product Owner requests the next eligible feature.
