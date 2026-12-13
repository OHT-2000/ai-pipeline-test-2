# Error code catalogue (API v1)

Every non-2xx response uses `application/problem+json` (RULE-101) with a `code` from this table.
Adding a code requires updating this file and the frontend error map (checked by a test).

| Code | HTTP | Meaning | Typical trigger |
|---|---|---|---|
| `MARKETPLACE_VALIDATION_FAILED` | 400 | Request body or parameter invalid; `errors[]` lists fields | Bean Validation failure |
| `MARKETPLACE_INVALID_FILTER` | 400 | Filter value not allowed, or `postedFrom` later than `postedTo` | Unknown sort/category/price range/date range; unknown admin user role/status filter |
| `MARKETPLACE_INVALID_PRICE_TERMS` | 400 | Price values violate RULE-502 | Negative or out-of-range amount |
| `MARKETPLACE_INVALID_AUCTION_WINDOW` | 400 | Auction window violates RULE-503 | End time > 30 days |
| `MARKETPLACE_WEAK_PASSWORD` | 400 | Password policy violated (RULE-302) | 8-character password |
| `MARKETPLACE_CONSENT_REQUIRED` | 400 | Mandatory consent missing (RULE-308) | Registration without terms |
| `MARKETPLACE_UNSUPPORTED_IMAGE` | 400 | Content type or dimensions rejected (RULE-510) | SVG upload |
| `MARKETPLACE_IMAGE_LIMIT_EXCEEDED` | 400 | More than 8 images attached to one listing (RULE-510) | Ninth image |
| `MARKETPLACE_INVALID_MESSAGE` | 400 | Message or comment empty, too long or contains HTML | `<script>` in body |
| `MARKETPLACE_INVALID_ROLE` | 400 | Role cannot be granted or revoked through the admin API (FR-407) | Granting `SELLER` |
| `MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED` | 400 | Mandatory `Idempotency-Key` absent (RULE-105) | Bid without header |
| `MARKETPLACE_UNAUTHENTICATED` | 401 | No or invalid access token | Expired JWT |
| `MARKETPLACE_INVALID_CREDENTIALS` | 401 | Login rejected | Wrong password |
| `MARKETPLACE_INVALID_REFRESH_TOKEN` | 401 | Refresh token unknown, expired or reused | Replayed rotated token |
| `MARKETPLACE_FORBIDDEN` | 403 | Role capability missing (RULE-403) | User calls admin endpoint |
| `MARKETPLACE_NOT_OWNER` | 403 | Authenticated but not the resource owner | Editing another seller's listing |
| `MARKETPLACE_ACCOUNT_SUSPENDED` | 403 | Account suspended (RULE-309) | Suspended user logs in |
| `MARKETPLACE_ACCOUNT_PENDING_DELETION` | 403 | Account in erasure grace period | Any action except cancellation |
| `MARKETPLACE_SELF_BIDDING` | 403 | Seller bid on own auction (RULE-702) | — |
| `MARKETPLACE_SELF_PURCHASE` | 403 | Seller bought own listing (RULE-805) | — |
| `MARKETPLACE_SELF_ROLE_CHANGE` | 403 | User changed own role (RULE-402) | — |
| `MARKETPLACE_SELF_MODERATION` | 403 | Moderator acted on own content/account (RULE-1006) | — |
| `MARKETPLACE_FORBIDDEN_TARGET` | 403 | Moderation target not allowed (RULE-1003) | Moderator suspends admin |
| `MARKETPLACE_NOT_FOUND` | 404 | Resource absent or hidden from this actor (RULE-403) | Unknown listing id |
| `MARKETPLACE_MEDIA_NOT_FOUND` | 404 | Media id unknown or not owned | — |
| `MARKETPLACE_EMAIL_TAKEN` | 409 | Email already registered (RULE-301) | — |
| `MARKETPLACE_VERSION_CONFLICT` | 409 | Stale `version` on update (RULE-508) | Two tabs editing |
| `MARKETPLACE_INVALID_STATE_TRANSITION` | 409 | Lifecycle or request transition not allowed (RULE-505, RULE-1303, RULE-1307, RULE-1403) | Publish an archived listing; edit a deleted comment; complete a closed privacy request |
| `MARKETPLACE_BID_TOO_LOW` | 409 | Bid below minimum (RULE-701); `meta.minimumAcceptableAmountMinor` | — |
| `MARKETPLACE_BID_OUTBID` | 409 | Concurrent bid won the race (RULE-709); `meta.currentHighAmountMinor` | — |
| `MARKETPLACE_AUCTION_CLOSED` | 409 | Auction not open (RULE-704) | Bid after end |
| `MARKETPLACE_AUCTION_TERMS_LOCKED` | 409 | Auction terms immutable after a bid (RULE-507) | — |
| `MARKETPLACE_BUY_NOW_UNAVAILABLE` | 409 | No buy-now price or auction closed (RULE-707) | — |
| `MARKETPLACE_ALREADY_SOLD` | 409 | Listing already has an order (RULE-802) | — |
| `MARKETPLACE_LISTING_HAS_ACTIVE_ORDER` | 409 | Listing cannot be archived while an order is `AWAITING_PAYMENT` or `PAID` (RULE-509) | — |
| `MARKETPLACE_CATEGORY_EXISTS` | 409 | Category slug already exists (FR-408) | — |
| `MARKETPLACE_CATEGORY_IN_USE` | 409 | Category has listings and cannot be deleted (FR-408) | — |
| `MARKETPLACE_DUPLICATE_REPORT` | 409 | Open report already exists (RULE-1001) | — |
| `MARKETPLACE_THREAD_CLOSED` | 409 | Message on closed inquiry (RULE-904) | — |
| `MARKETPLACE_LAST_ADMIN` | 409 | Would remove or erase the last admin (RULE-402, RULE-1303) | Revoking or erasing the last admin |
| `MARKETPLACE_IDEMPOTENCY_CONFLICT` | 409 | Same key, different body (RULE-105) | — |
| `MARKETPLACE_PAYMENT_WINDOW_CLOSED` | 409 | Order no longer payable (RULE-803) | — |
| `MARKETPLACE_DUPLICATE_RATING` | 409 | Order already rated (RULE-810) | Second rating |
| `MARKETPLACE_RATING_NOT_ALLOWED` | 409 | Order is not `COMPLETED` (RULE-810) | Rating before completion |
| `MARKETPLACE_METHOD_NOT_ALLOWED` | 405 | HTTP method not supported for the path | `DELETE /health` |
| `MARKETPLACE_PAYLOAD_TOO_LARGE` | 413 | Request body exceeds the configured limit | 20 MiB JSON body |
| `MARKETPLACE_IMAGE_TOO_LARGE` | 413 | Upload exceeds 5 MiB (RULE-510) | — |
| `MARKETPLACE_LISTING_NOT_PUBLISHABLE` | 422 | Publish prerequisites unmet (RULE-504); `errors[]` | No image attached |
| `MARKETPLACE_ACCOUNT_LOCKED` | 423 | Login lockout active (RULE-304) | — |
| `MARKETPLACE_RATE_LIMITED` | 429 | Rate limit exceeded (RULE-106); `Retry-After` header | — |
| `MARKETPLACE_EXPORT_THROTTLED` | 429 | Export requested twice in 24 h (RULE-1302) | — |
| `MARKETPLACE_INTERNAL_ERROR` | 500 | Unexpected failure; correlation id only | Unhandled exception |
| `MARKETPLACE_DEPENDENCY_UNAVAILABLE` | 503 | Database or local media storage unavailable | — |
| `MARKETPLACE_MEDIA_STORAGE_UNAVAILABLE` | 503 | Local media directory unavailable or full (ADR-005) | Disk full |

## Problem document

```json
{
  "type": "https://marketplace.example/problems/bid-too-low",
  "title": "Bid too low",
  "status": 409,
  "detail": "The minimum acceptable bid is 1050 minor units.",
  "instance": "corr-6f0c1a9e-2b0f-4c73-9f0e-0d6a3c1f5b21",
  "code": "MARKETPLACE_BID_TOO_LOW",
  "errors": [],
  "meta": { "minimumAcceptableAmountMinor": 1050 }
}
```

Client rules: `code` is the stable contract; `title`/`detail` are human text that may change; `errors[]`
is present for validation-shaped failures; `instance` equals the `X-Correlation-Id` response header.
