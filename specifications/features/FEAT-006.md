# FEAT-006 — Public catalog, search and listing detail (anonymous)

- Baseline / revision: `marketplace-v2-baseline-2` / r2
- Specification status: **ready** (Q-002 and Q-006 answered 2026-12-11; Q-016 answered 2026-12-13)
- Business owner / source references: SRC-1 "buyer can be anonymous or logged in", "product description",
  "product price"
- Depends on (FEAT IDs): FEAT-005, FEAT-002
- Requirement / RULE / NFR IDs: FR-601…FR-609, RULE-601…RULE-605, RULE-602, RULE-906, NFR-001, NFR-002,
  NFR-009, DB-001, DB-008, DB-012, DB-013

## 1. Business objective and boundaries (BA)
Most visitors arrive without an account. They must be able to browse, search, compare and inspect listings
without registering, while never seeing drafts, suspended content or other users' personal data.

Actors: visitor (anonymous), user (same view plus action flags). In scope: listing cards, keyword search,
filters, sorting, pagination, listing detail with image gallery, public bid history, derived auction state,
banner and category reference data used by the catalog page.
Exclusions: bidding and buying actions (FEAT-007/008), saved searches, recommendations, SEO sitemaps,
price-history charts, seller profile pages.

## 2. Functional requirements and workflows (BA)
- **FR-601** Anonymous visitors list `ACTIVE` listings paginated by 20 (max 100).
- **FR-602** Visitors search by keyword over title and description with the semantics of RULE-604.
- **FR-603** Visitors filter by category, sale mode, price range and posting date (`postedFrom`,
  `postedTo`), and sort by newest, ending soon, price ascending or descending.
- **FR-604** Visitors open a listing detail with description, condition, category, images and a seller
  summary: display name and city always, email and phone only when the seller enabled contact sharing
  (RULE-902, RULE-906).
- **FR-605** Auction details show current high bid (or start price), bid count, `endsAt`, server-computed
  remaining time and reserve-met state without exposing the reserve amount.
- **FR-606** Sold and expired listings remain reachable by direct link with their final state and price, and
  are excluded from default search results.
- **FR-607** Detail responses include `canBid` and `canBuyNow` flags computed for the caller (both `false`
  for anonymous visitors and for the seller's own listing).
- **FR-608** When the seller enabled contact sharing, the seller summary contains `email` and `phone`;
  otherwise `contact` is `null` and the detail page offers an "ask the seller" action that requires an
  account (Q-002).
- **FR-609** Listing cards and detail expose the product rating average and count, or a "no ratings" state
  when the listing has no ratings; comment counts and a comment preview come from FEAT-014.

Flows: browse → filter/sort → open detail → (anonymous) prompt to log in for actions. Failure: hidden or
unknown listing → `404 MARKETPLACE_NOT_FOUND`; invalid filter → `400 MARKETPLACE_INVALID_FILTER`.

## 3. Business rules and edge cases (BA)
RULE-601 (visibility), RULE-602 (anonymous data exposure), RULE-603 (pagination), RULE-604 (search),
RULE-605 (auction display), RULE-906 (contact-sharing consent). Edge cases: a listing suspended between search and detail returns 404 on
detail; a search query of one character is treated as no keyword; price filters use minor units and reject
negative values; sorting is stable with a tiebreaker id; `timeRemainingSeconds` never goes negative
(clamped to 0); an auction closing during pagination may appear on two pages — accepted.

## 4. Acceptance criteria (BA)
- **AC-060** An anonymous request to the catalog returns only `ACTIVE` listings, with drafts, suspended and
  archived listings absent even when they match the query.
- **AC-061** A keyword query matches title and description case-insensitively; a one-character query
  returns the unfiltered browse page rather than an error.
- **AC-062** Filters for category, sale mode and price range combine with AND semantics, and an invalid
  filter value returns `400 MARKETPLACE_INVALID_FILTER`.
- **AC-063** Pagination returns `page`, `size`, `totalElements`, `totalPages` and never more than 100 items;
  requesting `size=500` is capped or rejected with `400`.
- **AC-064** Listing detail for an anonymous visitor contains no email or phone when the seller has not
  enabled contact sharing, contains no moderation data for any user, and has `canBid`/`canBuyNow` `false`.
- **AC-065** Auction detail exposes the reserve-met flag but never the reserve amount, and
  `timeRemainingSeconds` is 0 after the end time.
- **AC-066** A `SOLD` or `EXPIRED` listing is absent from default catalog results but reachable by direct
  link with its final state and price.
- **AC-067** When the seller enables contact sharing, an anonymous listing detail returns `seller.contact`
  with email and phone; when the seller disables it, the next response returns `seller.contact = null`
  within 60 seconds; a suspended seller's listings never expose contact details even if the flag is set.
- **AC-152** Listing cards and detail return the rating average and count (or `null` when unrated), and the
  UI shows stars plus a text equivalent; a listing with no ratings shows "No ratings yet" rather than zero
  stars.

- **AC-068** The catalog and listing detail render at 1280x800 and 360x800 with search, filters, sort, pagination, listing cards, multi-image gallery, price and auction summary; the gallery shows thumbnails and opens a full-size view only when an image is clicked or activated, closes with Escape and restores focus; the catalog shows loading skeletons, an empty state and a no-results state with a clear-filters action; filter state is in the URL; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-069** A hidden or deleted listing renders the not-found page; an invalid filter shows a safe filter error with a clear action; the seller contact block shows email and phone only when `seller.contact` is present; anonymous action controls are replaced by a sign-in prompt without hiding the listing content.

## 5. Architecture and interface contracts (Architect)
Components: `catalog.api` (`CatalogController`), `catalog.application` (`SearchListings`, `GetListingDetail`,
`GetBidHistory`), `catalog.domain` (read projections), `catalog.infrastructure` (query repository using
full-text search and projections). Read-only module; no writes. Contracts: `contracts/api-v1.md` §7.
Trust boundary: public read; no personal data in projections. ADR-002 (FTS index), NFR-002 (query budgets).
Rating aggregates are read from `order_rating` and comment counts from `listing_comment` (FEAT-014).

## 6. Persistence and migration (Database Expert)
`V005__catalog_search.sql`: generated `listing.search_vector` (`tsvector`), GIN index, partial indexes for
`status='ACTIVE'` newest, category and `published_at` range, `auction (status, ends_at)` for "ending soon".
Read-only queries; no schema change to existing columns. Rating/comment aggregates use indexes from
`V013__ratings.sql` and `V014__comments.sql`. Query plan reviewed for the proposed 50 000-listing volume.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/catalog/**`,
`backend/src/main/resources/db/migration/V005__catalog_search.sql`,
`frontend/src/features/catalog/{CatalogPage.tsx,ListingCard.tsx,SearchFilters.tsx,ListingDetailPage.tsx}`.
Steps: projection records; repository with criteria and FTS ranking; sort mapping; rating aggregate
subquery; detail assembly with auction state and caller flags; public bid history projection with masked
display names; frontend grid with filters in the URL query string; skeleton and empty states; rating
display; tests tagged `feature-006`.
Discretion: ranking weights, filter UI layout, image gallery behaviour.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-601 | AC-060 | catalog with mixed statuses | only ACTIVE |
| TEST-602 | AC-061 | query "cam", "c" | matches / browse |
| TEST-603 | AC-062 | combined filters, bad filter | AND results / 400 |
| TEST-604 | AC-063 | size=500 | capped or 400, totals correct |
| TEST-605 | AC-064 | anonymous detail | no PII, flags false |
| TEST-606 | AC-065 | auction detail | reserveMet flag, no amount, 0 remaining |
| TEST-607 | AC-066 | sold listing | hidden in list, visible by id |
| TEST-608 | AC-067 | toggle sharing; suspend seller | contact present then null; never for suspended |
| TEST-609 | AC-152 | unrated and rated listing | `rating=null` then average/count; UI text equivalent |
Checks: `backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-006`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/catalog`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-060…AC-069 and AC-152 verified; checks pass; no blocker/major findings; query timings recorded in the
test log (not claimed as NFR-002 compliance without a load test); no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-002 answered 2026-12-11**: anonymous visitors browse and view detail only; bidding, buying and
contacting require an account, so `canBid`/`canBuyNow` are `false` for anonymous callers and the
"ask the seller" action redirects to login. **Q-006 answered**: seller contact details appear only when the
seller consented (AC-067). **Q-016 answered 2026-12-13**: product ratings show as average/count; no
seller reputation. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-068, AC-069, AC-152.
- **Screens/routes:** `/`, `/catalog`, `/catalog?query=...`, `/listings/:id`.
- **Layout and copy:** catalog with filter rail at desktop and bottom drawer at mobile; cards show image, title, rating stars with average/count, price/current bid, bid count, time remaining, seller display name and city; detail with 16:9 gallery, title, rating summary, price, condition, category, description, seller summary, comments preview, bid history and report action; gallery shows thumbnails and the main image opens full size in a dialog only on click, with "Close full-size image"; "No listings match these filters." with "Clear filters"; "Ask the seller" for contact when sharing is off.
- **Components and tokens:** `ListingCard`, `ImageGallery`, `PriceDisplay`, `Countdown`, `RatingStars`, `SearchFilters`, `Pagination`, `Skeleton`, `EmptyState`, `Alert`, `Badge`, `BannerSlot`.
- **Forms and validation:** search debounced; filters validated in the URL; price range in minor units; date range validated (`postedFrom ≤ postedTo`); invalid filter shows a filter alert; no free-text sort.
- **State matrix:** loading skeletons; empty catalog; no-results with filters; populated; unrated/rated; sold/expired direct-link state; 404 hidden listing; 400 invalid filter; 429; 5xx retry; contact present/absent; anonymous vs authenticated action flags.
- **Accessibility and responsive:** card title is the link; gallery thumbnails keyboard operable; full-size image dialog has a close control, focus trap and focus restore; countdown has a static end time and polite announcement at 60 s/close; rating text equivalent; filters in a focus-trapped drawer on mobile; no horizontal overflow; axe clean.
- **Browser scenarios and evidence:** browse catalog; search and filter; clear filters; open detail with contact sharing on and off; open a rated and an unrated listing; open the gallery full-size view and close it with Escape; open a sold listing; open a hidden listing. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-068, AC-069, AC-152.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-068, AC-069 and AC-152.
- Any candidate change invalidates all previous reviews.
