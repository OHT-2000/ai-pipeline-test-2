# FEAT-008 attempt 0002 review fixes

Candidate 1 (`7d0f2331`) failed independent code and QA review. This attempt addresses the findings below.

## Code review

- CR-001: idempotency records now store the endpoint and replay rejects a key reused on another endpoint with `MARKETPLACE_IDEMPOTENCY_CONFLICT`; a cross-order test covers the payment endpoint.
- CR-002: payment now performs the conditional `AWAITING_PAYMENT -> PAID` transition before inserting payment and ledger rows, so a failed transition cannot commit financial rows.
- CR-003: `markListingSold` returns the affected-row count; create and auction-win delete the just-inserted order and return `MARKETPLACE_ALREADY_SOLD` when the listing did not become SOLD.
- CR-004: `restoreListing` only updates a listing that is still `SOLD`, preserving moderation states.
- CR-005: order projections include buyer/seller account status and counterparty contact is withheld unless the counterparty is `ACTIVE`; a suspended-seller test covers it.
- CR-006 / QA-001: an already-EXPIRED order now returns `MARKETPLACE_PAYMENT_WINDOW_CLOSED`; a test pays after the expiry job.
- CR-007 / QA-007: non-buyer rating returns `MARKETPLACE_FORBIDDEN` and the test asserts the code.
- CR-008: pagination rejects an offset that would overflow.
- CR-009 / QA-002 / UX-004: terminal payment failures hide Pay now and offer Reload order; 5xx responses block the unsafe retry.
- CR-010: the frontend keeps one idempotency key per listing/order scope and uses a valid UUID fallback.
- CR-011 / UX-003: Purchases/Sales are toggle buttons with `aria-pressed` rather than an incomplete tabs pattern.
- CR-012 / QA-005 / QA-006: added cross-order idempotency, seller-payment, suspended-contact, auction cancel/expiry and 360x800 rating coverage.
- CR-013 / UX-005: payment and rating failure alerts receive focus.
- QA-004: catalog `commentCount` no longer duplicates the rating count and a test asserts it stays 0.

## UX review

- UX-001: Submit rating is disabled until a star is chosen.
- UX-006: the destructive cancel dialog includes the listing title and cannot be dismissed by clicking the backdrop.
- UX-007: both order page h1 elements use the shared `text-3xl` page-title size.
- UX-008: a duplicate-rating response replaces the form and explains the existing rating.
- UX-009: catalog and detail rating text now reads `x out of 5 (n ratings)` while keeping the accessible name.
