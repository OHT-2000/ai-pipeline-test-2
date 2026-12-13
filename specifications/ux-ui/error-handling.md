# Error handling and safe copy

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert; error contract owned by the Solution Architect and Tech Lead.
- Source of truth for codes: `specifications/contracts/error-codes.md`. The frontend maps the stable
  `code`; `title` and `detail` are never shown verbatim unless explicitly approved.
- Every error response is `application/problem+json` and carries `code`, `status`, `instance` (correlation
  id) and, for validation, `errors[]` and optional `meta`.

## 1. Global rules

- Never render raw exceptions, SQL, class names, stack traces, internal ids or another user's existence.
- Show the correlation id in a copyable, muted line for support on 5xx and unknown errors.
- Preserve form input on every failure. Do not clear or reset the form.
- Use `Alert` for persistent errors and `InlineError` for field errors. Toasts are never the only error
  surface.
- Retry is offered only for safe reads and for idempotent writes with the same `Idempotency-Key`; bids,
  orders and payments are not silently retried.
- A `401` triggers one refresh attempt; a second `401` redirects to login once.
- A `403` never redirects and never reveals whether the target exists.
- A `404` renders the not-found page or a "not available" panel; it does not distinguish hidden from
  absent.

## 2. Field errors

| Code | Field copy | Placement |
|---|---|---|
| `MARKETPLACE_VALIDATION_FAILED` | Use `errors[].message` only when it is a safe, user-facing message; otherwise map by field name | Inline + summary |
| `MARKETPLACE_WEAK_PASSWORD` | "Use 12–128 characters with at least three of: lower case, upper case, number, symbol." | Password field |
| `MARKETPLACE_CONSENT_REQUIRED` | "Accept the terms and privacy notice to continue." | Consent checkboxes |
| `MARKETPLACE_INVALID_PRICE_TERMS` | "Enter a valid price. Fixed price must be between 1.00 € and 1 000 000.00 €; auction terms must satisfy the minimum increment, reserve and buy-now rules." | Price/auction fields |
| `MARKETPLACE_INVALID_AUCTION_WINDOW` | "Choose an end time between 1 hour and 30 days from now." | End date field |
| `MARKETPLACE_INVALID_FILTER` | "One or more filters are not valid. Clear the filters and try again." | Filter panel |
| `MARKETPLACE_UNSUPPORTED_IMAGE` | "Use a JPEG, PNG or WebP image between 400×400 and 6000×6000 pixels." | Upload field |
| `MARKETPLACE_IMAGE_LIMIT_EXCEEDED` | "A listing can have at most 8 images." | Upload field |
| `MARKETPLACE_IMAGE_TOO_LARGE` | "Each image must be 5 MB or smaller." | Upload field |
| `MARKETPLACE_INVALID_MESSAGE` | "Messages must be 1–2000 characters of plain text." | Message field |
| `MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED` | "The request could not be completed safely. Reload and try again." | Global alert |
| `MARKETPLACE_PAYLOAD_TOO_LARGE` | "The request is too large. Reduce the content and try again." | Global alert |

## 3. Authentication and session

| Code | Copy | Placement / action |
|---|---|---|
| `MARKETPLACE_UNAUTHENTICATED` | "Sign in to continue." | Redirect to login with `returnTo` after one refresh attempt |
| `MARKETPLACE_INVALID_CREDENTIALS` | "Email or password is incorrect." | Login form global alert; keep email, clear password only if the user requests |
| `MARKETPLACE_INVALID_REFRESH_TOKEN` | "Your session has expired. Sign in again." | Clear auth state, redirect to login once |
| `MARKETPLACE_ACCOUNT_LOCKED` | "Too many failed attempts. Try again in 15 minutes." | Login form global alert; disable submit until the time passes |
| `MARKETPLACE_ACCOUNT_SUSPENDED` | "This account is suspended. Contact support if you believe this is a mistake." | Full-page state; no retry |
| `MARKETPLACE_ACCOUNT_PENDING_DELETION` | "This account is scheduled for deletion. You can cancel the deletion from the privacy page." | Full-page state with cancel action |
| `MARKETPLACE_EMAIL_TAKEN` | "An account already uses this email. Sign in or use another email." | Email field |
| `MARKETPLACE_RATE_LIMITED` | "Too many requests. Try again in {Retry-After} seconds." | Global alert; disable the action until then |
| `MARKETPLACE_EXPORT_THROTTLED` | "You can request one export every 24 hours. Try again later." | Privacy page alert |

## 4. Authorization and not found

| Code | Copy | Placement |
|---|---|---|
| `MARKETPLACE_FORBIDDEN` | "You do not have permission to do that." | No-access page or inline alert |
| `MARKETPLACE_NOT_OWNER` | "Only the seller who owns this listing can change it." | Inline alert on the editor |
| `MARKETPLACE_SELF_ROLE_CHANGE` | "You cannot change your own role." | Role editor alert |
| `MARKETPLACE_SELF_MODERATION` | "You cannot moderate your own content or account." | Moderation action alert |
| `MARKETPLACE_FORBIDDEN_TARGET` | "This account cannot be moderated by you." | Moderation action alert |
| `MARKETPLACE_SELF_BIDDING` | "You cannot bid on your own listing." | Bid panel alert |
| `MARKETPLACE_SELF_PURCHASE` | "You cannot buy or pay for your own listing." | Buy/payment alert |
| `MARKETPLACE_NOT_FOUND` | "This page or listing is not available." | Not-found page or panel |
| `MARKETPLACE_MEDIA_NOT_FOUND` | "That image is not available. Upload it again." | Upload field |

## 5. State, conflict and business rejections

| Code | Copy | Placement |
|---|---|---|
| `MARKETPLACE_VERSION_CONFLICT` | "This page was changed in another tab. Reload to see the latest version." | Global alert with reload action |
| `MARKETPLACE_INVALID_STATE_TRANSITION` | "This action is not available in the current state." | Inline alert; refresh state |
| `MARKETPLACE_BID_TOO_LOW` | "Your bid is too low. The minimum is {meta.minimumAcceptableAmountMinor}." | Bid field + inline alert |
| `MARKETPLACE_BID_OUTBID` | "Another bid was placed first. The current high bid is {meta.currentHighAmountMinor}." | Bid panel alert; focus amount |
| `MARKETPLACE_AUCTION_CLOSED` | "This auction has ended." | Bid panel disabled state |
| `MARKETPLACE_AUCTION_TERMS_LOCKED` | "Auction terms cannot change after the first bid." | Terms fields, read-only |
| `MARKETPLACE_BUY_NOW_UNAVAILABLE` | "Buy now is no longer available for this listing." | Buy panel disabled state |
| `MARKETPLACE_ALREADY_SOLD` | "This listing has already been sold." | Buy panel disabled state |
| `MARKETPLACE_DUPLICATE_REPORT` | "You already reported this listing. Moderators are reviewing it." | Report dialog alert |
| `MARKETPLACE_THREAD_CLOSED` | "This conversation is closed. You can still read it." | Message composer disabled |
| `MARKETPLACE_LAST_ADMIN` | "The last admin cannot be removed." | Role editor alert |
| `MARKETPLACE_IDEMPOTENCY_CONFLICT` | "This request conflicts with an earlier attempt. Reload and try again." | Global alert |
| `MARKETPLACE_PAYMENT_WINDOW_CLOSED` | "The payment window has closed. The order can no longer be paid." | Order payment panel |
| `MARKETPLACE_DUPLICATE_RATING` | "You already rated this order." | Rating form replaced by the submitted score |
| `MARKETPLACE_RATING_NOT_ALLOWED` | "You can rate this order after you confirm receipt." | Rating form hidden or disabled with explanation |
| `MARKETPLACE_INVALID_MESSAGE` | "Comments must be 1–1000 characters of plain text without HTML." | Comment field |
| `MARKETPLACE_LISTING_NOT_PUBLISHABLE` | "This listing is not ready to publish. Complete the highlighted items." | Error summary + fields |
| `MARKETPLACE_METHOD_NOT_ALLOWED` | "That action is not supported here." | Global alert |
| `MARKETPLACE_INTERNAL_ERROR` | "Something went wrong on our side. Try again. If it continues, share correlation id {instance}." | Global alert |
| `MARKETPLACE_DEPENDENCY_UNAVAILABLE` | "The service is temporarily unavailable. Your changes were not saved." | Persistent banner + retry |
| `MARKETPLACE_MEDIA_STORAGE_UNAVAILABLE` | "Images cannot be saved right now. Try again in a moment." | Upload field + retry |

## 6. Unknown codes and 5xx

- Unknown `code`: show "Something went wrong. Try again." plus the correlation id; log the code and route
  to the client logger without personal data.
- `5xx`: never show the server message. Show the safe fallback, a retry action for reads, and the
  correlation id. For writes, state that the result is unknown and instruct the user to reload before
  retrying.
- Do not auto-retry `POST` bid, order, payment, report, message or erasure requests.

## 7. Error copy test expectations

- Every code in `contracts/error-codes.md` has a mapped, non-empty message and a placement in this table;
  a frontend test fails when a code is unmapped.
- Copy contains no raw enum names, SQL, class names, stack traces or internal ids.
- Field errors are associated with inputs; global errors are announced and focusable.

## 8. Coverage enforcement

- The frontend keeps one `errors.ts` map keyed by the canonical `code`.
- A unit test reads `specifications/contracts/error-codes.md` or a generated fixture and fails when any
  canonical code has no mapping.
- A mapping test also fails when a copy string contains a raw enum, SQL fragment, class name, stack trace
  or internal id.
- Unknown codes use the safe fallback and show the correlation id; they never show server prose.
