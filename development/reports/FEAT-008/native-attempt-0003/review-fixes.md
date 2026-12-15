# FEAT-008 attempt 3 review fixes

Attempt 2 passed UX review but failed code and QA review on the same blocker.

## CR-101 / QA-001 (major)

`ordersApi` persisted one idempotency key per listing/order in sessionStorage and never cleared it. After a successful order or a terminal 4xx, a later Buy now or Pay retry replayed the stale stored response, so a buyer could not re-buy after cancelling or expiry in the same tab.

Fix: `withIdempotency` keeps the stored key only for an unknown outcome (5xx or network error) so a retry can replay the committed result. It clears the key after success and after any terminal 4xx. `ordersApi.test.ts` asserts a new key after success, the same key across 5xx retries, and a new key after a 409 conflict.

## UX-010 (minor)

Loading and error states on the order detail page used a bare `h1`; both now use the same `text-3xl` page-title size as the loaded page.

## UX-011 (minor)

A blocked payment action no longer removes the legitimate Cancel order action. Pay now is hidden and Reload order remains, while Cancel order stays available.
