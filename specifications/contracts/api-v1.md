# REST API contract v1

- Base path: `/api/v1` · Content type: `application/json` · Errors: `application/problem+json`
- Status: candidate as part of `marketplace-v2-baseline-4` (pending Product Owner approval).
- Conventions: money as `{"amountMinor": <long>, "currency": "EUR"}`; timestamps UTC ISO-8601; ids are
  UUID strings; lists paginated per RULE-603; every response echoes `X-Correlation-Id`.
- Authentication: `Authorization: Bearer <accessToken>` except endpoints marked *anonymous*.
- Idempotency: `Idempotency-Key` header required on `POST` bids, orders and payments (RULE-105).

## 1. Common schemas

```jsonc
// Page<T>
{ "content": [ /* T */ ], "page": 0, "size": 20, "totalElements": 137, "totalPages": 7 }

// Money
{ "amountMinor": 1999, "currency": "EUR" }

// SellerSummary — contact block is present ONLY when the seller enabled contact sharing (RULE-906)
{ "id": "uuid", "displayName": "Jane D.", "city": "Berlin",
  "contact": { "email": "jane@example.com", "phone": "+4915112345678" } }  // or "contact": null

// UserSummary (never contains email or phone)
{ "id": "uuid", "displayName": "Jane D.", "city": "Berlin" }

// Role enum: USER | SELLER | MODERATOR | ADMIN
```

## 2. Health and reference data

| Method | Path | Auth | Success | Errors |
|---|---|---|---|---|
| GET | `/health` | anonymous | `200 {"status":"UP","db":"UP","version":"..."}`; `503` when a dependency is down | 503 |
| GET | `/categories` | anonymous | `200 [{ "id","slug","name","sortOrder" }]` active only | — |

## 3. Authentication and profile (FEAT-003)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| POST | `/auth/register` | anonymous | `{email, password, displayName, phone?, city?, acceptedTerms, acceptedPrivacy, marketingOptIn?, termsVersion, privacyVersion}` | `201 {user, accessToken}` + refresh cookie | 400, 409, 429 |
| POST | `/auth/login` | anonymous | `{email, password}` | `200 {user, accessToken, expiresInSeconds}` + refresh cookie | 401, 403, 423, 429 |
| POST | `/auth/refresh` | cookie | — | `200 {accessToken, expiresInSeconds}` + rotated cookie | 401 |
| POST | `/auth/logout` | cookie/optional bearer | — | `204` (always, also when no token) | — |
| POST | `/auth/password-reset/request` | anonymous | `{email}` | `202` always, identical body | 429 |
| POST | `/auth/password-reset/confirm` | anonymous | `{token, newPassword}` | `204` (revokes all sessions) | 400 |
| GET | `/me` | bearer | — | `200 {id,email,displayName,phone,city,contactSharingEnabled,roles,status,createdAt,consents[]}` | 401, 403 |
| PATCH | `/me` | bearer | `{displayName?, phone?, city?, contactSharingEnabled?}` | `200` updated profile (enabling/disabling records a `CONTACT_SHARING` consent event and an audit entry) | 400, 401, 409 |
| PUT | `/me/password` | bearer | `{currentPassword, newPassword}` | `204` (revokes all sessions) | 400, 401 |

`user` in auth responses: `{ id, email, displayName, roles[], status }`; registration grants `SELLER`.
Refresh cookie: `marketplace_refresh`, `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth`,
`Max-Age=1209600`.

## 4. Role and category administration (FEAT-004)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| GET | `/admin/users` | ADMIN | `?query=&role=&status=&page=&size=` | `200 Page<UserAdminView>` | 400 (`MARKETPLACE_INVALID_FILTER`), 401, 403 |
| POST | `/admin/users/{userId}/roles` | ADMIN | `{role: "MODERATOR"\|"ADMIN"}` | `200 UserAdminView` (idempotent) | 401, 403, 404, 409 |
| DELETE | `/admin/users/{userId}/roles/{role}` | ADMIN | — | `200 UserAdminView` | 401, 403, 404, 409 (`MARKETPLACE_LAST_ADMIN`) |
| GET | `/admin/categories` | ADMIN | — | `200 [CategoryView]` (incl. inactive) | 401, 403 |
| POST | `/admin/categories` | ADMIN | `{slug,name,sortOrder}` | `201 CategoryView` | 400, 401, 403, 409 |
| PUT | `/admin/categories/{id}` | ADMIN | `{name,sortOrder,active}` | `200 CategoryView` | 400, 401, 403, 404 |
| DELETE | `/admin/categories/{id}` | ADMIN | — | `204` (only when unused) | 401, 403, 404, 409 |

`UserAdminView`: `{ id, email, displayName, roles[], status, createdAt, lastLoginAt }`.
Granting `USER` or `SELLER` returns `400 MARKETPLACE_VALIDATION_FAILED` (implicit/registration-managed
roles). Category administration is owned by FEAT-004 (Q-032); `/admin` overview links are part of the same
feature.

## 5. Media uploads (FEAT-005)

| Method | Path | Auth | Body | Success | Errors |
|---|---|---|---|---|---|
| POST | `/media/uploads` | bearer + `SELLER` | `multipart/form-data`: `file`, `purpose` (`LISTING`\|`BANNER`) | `201 {mediaId, status:"READY", storagePath, width, height, contentType, byteSize, contentUrl}` | 400, 401, 403, 413, 429, 503 |
| GET | `/media/{mediaId}/content` | owner or public when attached | — | `200` image bytes with `Content-Type` and cache headers | 401, 403, 404 |
| DELETE | `/media/{mediaId}` | bearer (owner) | — | `204` (only when unattached) | 401, 404, 409 |

Uploads are streamed to a temporary file, validated (magic bytes, ≤ 5 MiB, 400–6000 px) and stored under
the local `MEDIA_ROOT`. The client never supplies a path or filename used on disk; `storagePath` is the
server-generated relative path. `contentUrl` is `/api/v1/media/{mediaId}/content`. `PATCH` with
`{position}` moves an attached image and keeps positions contiguous from 0; the primary image does not
change unless the moved image is currently primary.

## 6. Listings (FEAT-005)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| POST | `/listings` | bearer + `SELLER` | `ListingDraftRequest` | `201 ListingManageView` (`DRAFT`) | 400, 401, 403 |
| GET | `/listings/mine` | bearer | `?status=&page=&size=` | `200 Page<ListingManageView>` | 401 |
| GET | `/listings/{id}/manage` | owner | — | `200 ListingManageView` | 401, 403, 404 |
| PUT | `/listings/{id}` | owner + `SELLER` | `ListingDraftRequest` + `version` | `200 ListingManageView` | 400, 401, 403, 404, 409 |
| POST | `/listings/{id}/publish` | owner + `SELLER` | `{version}` | `200 ListingManageView` (`ACTIVE`) | 400, 401, 403, 404, 409, 422 |
| POST | `/listings/{id}/archive` | owner | `{version}` | `200 ListingManageView` (`ARCHIVED`) | 401, 403, 404, 409 |
| DELETE | `/listings/{id}` | owner | — | `204` (draft without order only) | 401, 403, 404, 409 |
| POST | `/listings/{id}/images` | owner + `SELLER` | `{mediaId, primary?: bool}` | `200 ListingManageView` | 400, 401, 403, 404, 409 |
| PATCH | `/listings/{id}/images/{imageId}` | owner + `SELLER` | `{position}` | `200 ListingManageView` | 400, 401, 403, 404, 409 |
| DELETE | `/listings/{id}/images/{imageId}` | owner | — | `200 ListingManageView` | 401, 403, 404, 409 |

```jsonc
// ListingDraftRequest
{
  "title": "Vintage camera",            // 5..120
  "description": "Fully working ...",   // 20..4000, plain text
  "categoryId": "uuid",
  "condition": "GOOD",                  // NEW|LIKE_NEW|GOOD|FAIR|FOR_PARTS
  "saleMode": "AUCTION",                // FIXED_PRICE|AUCTION
  "price": { "amountMinor": 5000, "currency": "EUR" },          // FIXED_PRICE only
  "auction": {                          // AUCTION only
    "startPrice": { "amountMinor": 1000, "currency": "EUR" },
    "reservePrice": { "amountMinor": 8000, "currency": "EUR" },  // optional
    "buyNowPrice": { "amountMinor": 20000, "currency": "EUR" },  // optional
    "minimumIncrement": { "amountMinor": 100, "currency": "EUR" },
    "endsAt": "2026-12-20T18:00:00Z"
  }
}

// ListingManageView
{
  "id": "uuid", "status": "DRAFT", "version": 3,
  "title": "...", "description": "...", "category": {"id","slug","name"},
  "condition": "GOOD", "saleMode": "AUCTION",
  "price": null, "auction": { "startPrice": {...}, "reservePrice": {...}, "buyNowPrice": {...},
                              "minimumIncrement": {...}, "endsAt": "...", "status": "SCHEDULED",
                              "currentHighBid": null, "bidCount": 0 },
  "images": [ { "id","previewUrl","primary":true,"width":1200,"height":900 } ],
  "publishedAt": null, "archivedAt": null, "suspendedReasonCode": null,
  "createdAt": "...", "updatedAt": "..."
}
```

## 7. Public catalog (FEAT-006)

| Method | Path | Auth | Query | Success | Errors |
|---|---|---|---|---|---|
| GET | `/catalog/listings` | anonymous | `query, category, saleMode, minPriceMinor, maxPriceMinor, postedFrom, postedTo, sort=newest\|ending_soon\|price_asc\|price_desc, page, size` | `200 Page<ListingCard>` | 400 |
| GET | `/catalog/listings/{id}` | anonymous | — | `200 ListingDetail` | 404 |
| GET | `/catalog/listings/{id}/bids` | anonymous | `?page=&size=` | `200 Page<BidView>` (bidder masked) | 404 |

```jsonc
// ListingCard
{ "id":"uuid","title":"...","primaryImageUrl":"...","saleMode":"AUCTION",
  "price": {"amountMinor":1999,"currency":"EUR"},            // fixed price
  "currentHighBid": {"amountMinor":2100,"currency":"EUR"},   // auction, null when no bids
  "bidCount": 4, "endsAt":"2026-12-20T18:00:00Z","timeRemainingSeconds": 812345,
  "postedAt":"2026-12-01T10:00:00Z",
  "rating": {"average": 4.6, "count": 18},                   // null when no ratings
  "commentCount": 3,
  "reserveMet": false,
  "seller":{"id":"uuid","displayName":"Jane D.","city":"Berlin",
            "contact": null},   // populated only when the seller enabled contact sharing
  "category":{"slug":"electronics","name":"Electronics"} }

// BidView (public)
{ "amount": {"amountMinor":2100,"currency":"EUR"}, "placedAt":"...", "bidderDisplayName":"J***e" }
```

`GET /catalog/listings/{id}` returns `ListingCard` fields plus `description`, `condition`, `images[]`,
`seller` (`SellerSummary`, with `contact` only when the seller enabled sharing), `auction` summary,
`comments` (first page of public comments, same shape as §15) and `canBid`/`canBuyNow` flags computed for
the caller (`false` for anonymous callers).

## 8. Bidding and buy-now (FEAT-007)

| Method | Path | Auth | Body | Success | Errors |
|---|---|---|---|---|---|
| POST | `/listings/{id}/bids` | bearer + `Idempotency-Key` | `{amount: Money}` | `201 {bid, currentHighBid, bidCount, minimumNextBid}` | 400, 401, 403, 404, 409, 429 |
| POST | `/listings/{id}/buy-now` | bearer + `Idempotency-Key` | `{}` | `201 OrderView` | 400, 401, 403, 404, 409, 429 |
| GET | `/catalog/listings/{id}/events` | anonymous | SSE | `text/event-stream` with `bid` and `closed` events | 404 |

SSE event payloads contain only public auction state and masked bidder names; the stream is best-effort
and the REST detail endpoint remains authoritative (RULE-713, ADR-011).

Errors: `MARKETPLACE_BID_TOO_LOW` (`meta.minimumAcceptableAmountMinor`), `MARKETPLACE_BID_OUTBID`
(`meta.currentHighAmountMinor`), `MARKETPLACE_SELF_BIDDING`, `MARKETPLACE_AUCTION_CLOSED`,
`MARKETPLACE_BUY_NOW_UNAVAILABLE`, `MARKETPLACE_ALREADY_SOLD`.

## 9. Orders and simulated payment (FEAT-008)

| Method | Path | Auth | Body | Success | Errors |
|---|---|---|---|---|---|
| POST | `/orders` | bearer + `Idempotency-Key` | `{listingId}` | `201 OrderView` (`AWAITING_PAYMENT`) | 400, 401, 403, 404, 409 |
| GET | `/orders` | bearer | `?role=buyer\|seller&status=&page=&size=` | `200 Page<OrderSummary>` | 401 |
| GET | `/orders/{id}` | buyer, seller, admin | — | `200 OrderView` (contact details only when `PAID+`) | 401, 403, 404 |
| POST | `/orders/{id}/payment` | buyer + `Idempotency-Key` | `{}` | `200 OrderView` (`PAID`) | 400, 401, 403, 404, 409 |
| POST | `/orders/{id}/cancel` | buyer | `{}` | `200 OrderView` (`CANCELLED`) | 401, 403, 404, 409 |
| POST | `/orders/{id}/confirm-receipt` | buyer | `{}` | `200 OrderView` (`COMPLETED`) | 401, 403, 404, 409 |
| POST | `/orders/{id}/rating` | buyer | `{stars: 1..5}` | `201 {orderId, listingId, stars, createdAt}` | 400, 401, 403, 404, 409 |

```jsonc
// OrderView
{ "id":"uuid","status":"AWAITING_PAYMENT","origin":"BUY_NOW","listingId":"uuid",
  "listingTitle":"...","buyer":{"id","displayName"},"seller":{"id","displayName"},
  "itemPrice":{"amountMinor":1999,"currency":"EUR"},
  "fee":{"amountMinor":0,"currency":"EUR"},
  "total":{"amountMinor":1999,"currency":"EUR"},
  "paymentDueAt":"...","paidAt":null,"completedAt":null,"createdAt":"...",
  "counterpartyContact": null,   // {email, phone} only when status in (PAID, COMPLETED)
  "payment": null,               // {provider:"SIMULATED", status:"CAPTURED", capturedAt:"..."}
  "canRate": false,              // true for the buyer of a COMPLETED order without a rating
  "rating": null }               // {stars, createdAt} once rated
```

Rating errors: `MARKETPLACE_DUPLICATE_RATING` (409), `MARKETPLACE_RATING_NOT_ALLOWED` (409), plus the
standard authorization and validation errors (RULE-810).

## 10. Inquiries (FEAT-009)

Inquiry payloads never contain email or phone; the thread is the private channel when the seller has not
enabled contact sharing (RULE-902). Message bodies are readable only by the two participants; there is no
admin or moderator message-read endpoint (RULE-905).

| Method | Path | Auth | Body | Success | Errors |
|---|---|---|---|---|---|
| POST | `/inquiries` | bearer | `{listingId}` | `200 InquiryView` (existing thread returned, not duplicated) | 400, 401, 403, 404 |
| GET | `/inquiries` | bearer | `?role=buyer\|seller&page=&size=` | `200 Page<InquirySummary>` | 400 (`MARKETPLACE_INVALID_FILTER`), 401 |
| GET | `/inquiries/{id}` | participant | — | `200 InquiryView` with messages | 401, 403, 404 |
| POST | `/inquiries/{id}/messages` | participant | `{body}` | `201 MessageView` | 400, 401, 403, 404, 409, 429 |
| POST | `/inquiries/{id}/close` | seller | `{}` | `200 InquiryView` | 401, 403, 404, 409 |

## 11. Reports and moderation (FEAT-010)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| POST | `/reports` | bearer | `{listingId, reasonCode, details?}` | `201 {id,status:"OPEN",createdAt}` | 400, 401, 403, 404, 409, 429 |
| GET | `/moderation/reports` | MODERATOR/ADMIN | `?status=OPEN&page=&size=` | `200 Page<ReportView>` | 401, 403 |
| POST | `/moderation/reports/{id}/resolve` | MODERATOR/ADMIN | `{outcome:"ACTIONED"\|"DISMISSED", notes}` | `200 ReportView` | 400, 401, 403, 404, 409 |
| POST | `/moderation/listings/{id}/hide` | MODERATOR/ADMIN | `{reasonCode, notes}` | `200 {listingId,status:"SUSPENDED"}` | 400, 401, 403, 404, 409 |
| POST | `/moderation/listings/{id}/restore` | MODERATOR/ADMIN | `{notes}` | `200 {listingId,status:"ACTIVE"\|"EXPIRED"}` | 401, 403, 404, 409 |
| POST | `/moderation/users/{id}/suspend` | MODERATOR/ADMIN | `{reasonCode, notes}` | `200 {userId,status:"SUSPENDED"}` | 400, 401, 403, 404, 409 |
| POST | `/moderation/users/{id}/unsuspend` | MODERATOR/ADMIN | `{notes}` | `200 {userId,status:"ACTIVE"}` | 401, 403, 404, 409 |
| GET | `/moderation/actions` | MODERATOR/ADMIN | `?targetType=&targetId=&page=&size=` | `200 Page<ModerationActionView>` | 401, 403 |

`reasonCode` enum: `PROHIBITED_ITEM | FRAUD | MISLEADING | OFFENSIVE | SPAM | OTHER`.
`targetType` enum: `LISTING | USER | COMMENT | REPORT`. Report resolution records `RESOLVE_REPORT` with
`targetType = REPORT` and the report id; comment deletion is owned by FEAT-014 §15 and records
`DELETE_COMMENT` with `targetType = COMMENT`. There is no admin message-read endpoint (RULE-905).

## 12. Banners (FEAT-011)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| GET | `/banners` | anonymous | `?slot=HOME_HERO\|CATALOG_SIDE\|LISTING_DETAIL` | `200 [{id,title,imageUrl,altText,targetUrl,slot}]` | 400 |
| POST | `/banners/{id}/impression` | anonymous | `{}` | `204` | 404 |
| GET | `/banners/{id}/click` | anonymous | — | `302 Location: targetUrl` | 404 |
| GET | `/admin/banners` | ADMIN | `?active=&page=&size=` | `200 Page<BannerAdminView>` | 401, 403 |
| POST | `/admin/banners` | ADMIN | `BannerRequest` | `201 BannerAdminView` | 400, 401, 403 |
| PUT | `/admin/banners/{id}` | ADMIN | `BannerRequest` + `version` | `200 BannerAdminView` | 400, 401, 403, 404, 409 |
| DELETE | `/admin/banners/{id}` | ADMIN | — | `204` (soft delete) | 401, 403, 404 |
| GET | `/admin/banners/{id}/stats` | ADMIN | `?from=&to=` | `200 [{date,impressions,clicks}]` | 400 (`MARKETPLACE_INVALID_FILTER`), 401, 403, 404 |

```jsonc
// BannerRequest
{ "title":"Winter sale", "mediaId":"uuid", "altText":"Winter sale up to 50%",
  "targetUrl":"https://example.com/winter", "slot":"HOME_HERO",
  "startsAt":"2026-12-01T00:00:00Z", "endsAt":"2027-01-15T00:00:00Z",
  "active": true, "priority": 10, "maxClicks": 5000 }   // null/omitted = no cap
```

`GET /banners` omits banners whose `maxClicks` has been reached; `GET /banners/{id}/click` returns `404`
after the cap (RULE-1107).

## 13. Telemetry and audit (FEAT-012)

| Method | Path | Auth | Query | Success | Errors |
|---|---|---|---|---|---|
| GET | `/admin/metrics` | ADMIN | `?from=YYYY-MM-DD&to=YYYY-MM-DD` | `200 {from,to,metrics:[{name,points:[{date,value}]}]}` | 400, 401, 403 |
| GET | `/admin/audit` | ADMIN | `?targetType=&targetId=&actorId=&page=&size=` | `200 Page<AuditEntryView>` | 400, 401, 403 |
| GET | `/actuator/prometheus` | network-restricted | — | Prometheus text format | — |
| GET | `/actuator/health` | network-restricted | — | Spring health JSON | — |

Metric names: `registrations_total`, `listings_published_total`, `bids_accepted_total`,
`orders_paid_total`, `banner_impressions_total`, `banner_clicks_total` (daily `metric_daily`), plus
Micrometer HTTP metrics `http_server_requests_seconds`.

## 14. Privacy (FEAT-013)

| Method | Path | Auth | Body | Success | Errors |
|---|---|---|---|---|---|
| POST | `/me/privacy/exports` | bearer | `{}` | `202 {requestId,status:"REQUESTED"}` | 401, 429 |
| GET | `/me/privacy/requests` | bearer | — | `200 [PrivacyRequestView]` | 401 |
| GET | `/me/privacy/exports/{requestId}/download` | bearer (owner) | — | `200 application/zip` (link valid 24 h) | 401, 404, 410 |
| POST | `/me/privacy/erasure` | bearer | `{}` | `202 {requestId,status:"REQUESTED",graceEndsAt}` | 401, 409 |
| POST | `/me/privacy/erasure/cancel` | bearer (PENDING_DELETION) | `{}` | `200 {status:"ACTIVE"}` | 401, 404, 409 |
| GET | `/admin/privacy/requests` | ADMIN | `?type=&status=&page=&size=` | `200 Page<PrivacyRequestAdminView>` | 400, 401, 403 |
| PATCH | `/admin/privacy/requests/{id}` | ADMIN | `{status:"COMPLETED"\|"CANCELLED"}` | `200 PrivacyRequestAdminView` (audited; never exposes export contents) | 400, 401, 403, 404, 409 |

## 15. Comments (FEAT-014)

| Method | Path | Auth | Body / query | Success | Errors |
|---|---|---|---|---|---|
| GET | `/catalog/listings/{id}/comments` | anonymous | `?page=&size=` | `200 Page<CommentView>` (visible comments only) | 404 |
| POST | `/listings/{id}/comments` | bearer | `{body}` | `201 CommentView` | 400, 401, 403, 404, 409, 429 |
| PATCH | `/comments/{id}` | bearer (author) | `{body, version}` | `200 CommentView` | 400, 401, 403, 404, 409 |
| DELETE | `/comments/{id}` | bearer (author) | — | `204` (soft delete) | 401, 403, 404, 409 |
| POST | `/moderation/comments/{id}/delete` | MODERATOR/ADMIN | `{reasonCode, notes}` | `200 {commentId, deletedAt}` (soft delete) | 400, 401, 403, 404, 409 |

```jsonc
// CommentView
{ "id":"uuid", "body":"Is this still available?", "author":{"displayName":"Jane D."},
  "createdAt":"2026-12-13T09:00:00Z", "editedAt":null, "version":0,
  "canEdit": false, "canDelete": false }
```

Public comments never include email, phone or user ids. `canEdit` is true for the author within 15 minutes;
`canDelete` is true for the author and for a moderator/admin. Moderator deletion is owned by FEAT-014,
uses `POST /moderation/comments/{id}/delete`, and requires a reason; it records `DELETE_COMMENT` with
`targetType = COMMENT`. An edit with a stale `version` returns `409
MARKETPLACE_VERSION_CONFLICT`; editing a deleted comment returns `409
MARKETPLACE_INVALID_STATE_TRANSITION`. HTML is rejected; body length 1–1000 (RULE-1401…RULE-1404).

## 16. Real-time auction events (FEAT-007)

`GET /api/v1/catalog/listings/{id}/events` returns `text/event-stream`. Event names:

```text
event: bid
data: {"listingId":"uuid","currentHighBid":{"amountMinor":2100,"currency":"EUR"},
       "bidCount":5,"minimumNextBid":{"amountMinor":2200,"currency":"EUR"},
       "bidderDisplayName":"J***e","placedAt":"2026-12-13T09:00:00Z"}

event: closed
data: {"listingId":"uuid","auctionStatus":"CLOSED_SOLD","listingStatus":"SOLD",
       "finalPrice":{"amountMinor":2100,"currency":"EUR"}}
```

The stream sends a heartbeat comment every 20 s. It is anonymous, contains no personal data beyond the
masked display name, and is closed shortly after the auction ends (ADR-011).

## 17. Anonymous endpoint summary

`GET /health`, `GET /categories`, `GET /catalog/**` (including listing comments and the SSE stream),
`GET /media/{id}/content` for attached images, `GET /banners`, `POST /banners/{id}/impression`,
`GET /banners/{id}/click`, `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`,
`POST /auth/logout`, `POST /auth/password-reset/*`. Every other endpoint requires a bearer token.
