# Assumptions (A-01 … A-18)

Defaults recorded by the BA/Architect passes where the sources are silent. The `marketplace-v2-baseline-4` candidate carries them forward; they were confirmed by prior approvals unless overridden. They were carried forward from approved
`marketplace-v2-baseline-1`. Assumptions whose
substance is entailed by a Product Owner answer are marked "covered by Q-xxx"; assumptions introduced by
SRC-2 are marked "SRC-2".

| ID | Assumption | Affected features | Status | Risk if wrong |
|---|---|---|---|---|
| A-01 | Single currency `EUR`, single locale `en`, single region. | 001, 005, 006, 008 | confirmed by prior baseline approval; carried forward | Model and UI changes; low effort |
| A-02 | No branding defined; UI uses the neutral name "Marketplace". | 002, 011 | confirmed by prior baseline approval; carried forward | Cosmetic |
| A-03 | Flat, admin-managed categories seeded with Electronics, Fashion, Home & Garden, Collectibles, Other. | 005, 006 | confirmed by prior baseline approval; carried forward | Data reseed only |
| A-04 | Condition values `NEW, LIKE_NEW, GOOD, FAIR, FOR_PARTS`. | 005, 006 | confirmed by prior baseline approval; carried forward | Enum change |
| A-05 | Shipping and tax out of scope; order total equals item price. | 008 | covered by Q-003 | Schema/UI change |
| A-06 | Platform fee 0 %; order carries a fee field fixed to 0. | 008, 013 | covered by Q-003 | Pricing/ledger change |
| A-07 | Buyer confirms receipt; automatic completion after 14 days. | 008 | covered by Q-003 | Lifecycle change |
| A-08 | Payment window 48 hours; unpaid orders expire without a second-chance offer. | 008 | covered by Q-003 | Lifecycle change |
| A-09 | Auction: duration 1 hour–30 days, optional reserve, optional buy-now, minimum increment, no anti-sniping extension, bids final. | 005, 007 | seller choice covered by Q-001; sub-parameters confirmed by prior baseline approval; carried forward | Core mechanic change |
| A-10 | Email delivery stubbed (logging adapter); no verification email. | 003, 013 | covered by Q-007 | Trust/abuse impact |
| A-11 | Images are stored on the application's local filesystem (`MEDIA_ROOT` volume) with a server-generated relative path in the database; limits per RULE-510. | 005, 011 | confirmed by Q-018, 2026-12-13 | Storage/deployment change |
| A-12 | Post-moderation: listings publish immediately, moderators act on reports. | 005, 010 | covered by Q-004 | Workflow change |
| A-13 | Contact sharing is an **account-level** consent (`contactSharingEnabled`, default off, revocable, audited). Per-listing granularity is out of baseline 1 (Q-015). | 003, 006, 009, 013 | confirmed by Q-015, 2026-12-13 | Per-listing control would need a listing column and UI |
| A-14 | Registration grants the `SELLER` capability; `USER` is implicit; only `SELLER` may create or publish listings. | 003, 004, 005 | confirmed by Q-020, 2026-12-13 | Role model/UI change |
| A-15 | JPA entities are code-first; Flyway is the only schema mechanism; `ddl-auto=validate` in shared environments. | 001, all | confirmed by prior baseline approval; carried forward | Schema drift if violated |
| A-16 | A product rating is one 1–5 star score per completed order, from the buyer, with no free text; listings show average and count. Seller reputation is out of scope. | 006, 008, 013 | confirmed by Q-016, 2026-12-13 | Rating model/UI change |
| A-17 | A banner may have an optional aggregate `maxClicks`; once total anonymous clicks reach it, the banner is no longer served. No per-user tracking. | 011 | confirmed by Q-021, 2026-12-13 | Banner serving change |
| A-18 | Comments are public plain text (1–1000 chars) on visible listings; authors may soft-delete their own; moderators may soft-delete any with a reason and audit; retained 24 months. | 014, 010, 013 | confirmed by Q-017, 2026-12-13 | Moderation/retention change |

## Confirmation record

| Assumption | Decision | Date | Evidence |
|---|---|---|---|
| A-05…A-08, A-10, A-12 | covered by Product Owner answers Q-003, Q-007, Q-004 | 2026-12-11 | `open-questions.md` resolution log |
| A-09 (mode selection) | covered by Product Owner answer Q-001 | 2026-12-11 | `open-questions.md` resolution log |
| A-01…A-04, A-09 (sub-parameters), A-11, A-13 | confirmed | — | Confirmed by `marketplace-v2-baseline-1` approval; carried forward into baseline-4 |
| A-14, A-16, A-18 | confirmed by Q-020, Q-016, Q-017 | 2026-12-13 | `open-questions.md` D3-A, D1-A, D2-A |
| A-13, A-17 | confirmed by Q-015, Q-021 | 2026-12-13 | `open-questions.md` |
| A-11 | confirmed by Q-018 | 2026-12-13 | `open-questions.md` |
| A-15 | confirmed | — | Technical default; confirmed by `marketplace-v2-baseline-1` approval; carried forward into baseline-4 |
