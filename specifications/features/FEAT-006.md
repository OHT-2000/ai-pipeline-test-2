# FEAT-006 — Public catalog, search and listing detail (anonymous)

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-002 and Q-006 answered 2026-12-11; Q-016 rating display is delivered by FEAT-008)
- Business owner / source references: SRC-1 "buyer can be anonymous or logged in", "product description",
  "product price"
- Depends on (FEAT IDs): FEAT-005, FEAT-002
- Requirement / RULE / NFR IDs: FR-601…FR-609, RULE-601…RULE-604, RULE-906, NFR-001,
  NFR-002, NFR-009, DB-001, DB-008

## 1. Business objective and boundaries (BA)
Most visitors arrive without an account. They must be able to browse, search, compare and inspect listings
without registering, while never seeing drafts, suspended content or other users' personal data.

Actors: visitor (anonymous), user (same view plus action flags). In scope: listing cards, keyword search,
filters, sorting, pagination, listing detail base with image gallery, banner and category reference data
used by the catalog page. Auction panel is FEAT-007; rating display is FEAT-008; comments are FEAT-014.
Exclusions: bidding and buying actions (FEAT-007/008), saved searches, recommendations, SEO sitemaps,
price-history charts, seller profile pages.

## 2. Functional requirements and workflows (BA)
- **FR-601** Anonymous visitors list `ACTIVE` listings paginated by 20 (max 100).
- **FR-602** Visitors search by keyword over title and description with the semantics of RULE-604.
- **FR-603** Visitors filter by category, sale mode, price range and posting date (`postedFrom`,
  `postedTo`).
- **FR-604** Visitors open a listing detail with description, condition, category, images and a seller
  summary: display name and city always, email and phone only when the seller enabled contact sharing
  (RULE-902, RULE-906).
- **FR-605** Visitors sort the catalog by newest, ending soon, price ascending or price descending
  (RULE-603).
- **FR-606** Sold and expired listings remain reachable by direct link with their final state and price, and
  are excluded from default search results.
- **FR-607** Detail responses include `canBid` and `canBuyNow` flags computed for the caller (both `false`
  for anonymous visitors and for the seller's own listing).
- **FR-608** When the seller enabled contact sharing, the seller summary contains `email` and `phone`;
  otherwise `contact` is `null` and the detail page offers an "ask the seller" action that requires an
  account (Q-002).
- **FR-609** Listing cards and detail expose the base listing fields and seller summary; rating display is
  delivered by FEAT-008 FR-812 and comment count/preview by FEAT-014 FR-1401.

Flows: browse → filter/sort → open detail → (anonymous) prompt to log in for actions. Failure: hidden or
unknown listing → `404 MARKETPLACE_NOT_FOUND`; invalid filter → `400 MARKETPLACE_INVALID_FILTER`.

## 3. Business rules and edge cases (BA)
RULE-601 (visibility), RULE-602 (anonymous data exposure), RULE-603 (pagination), RULE-604 (search),
RULE-906 (contact-sharing consent). Edge cases: a listing suspended between search and detail returns 404
on detail; a search query of one character is treated as no keyword; price filters use minor units and
reject negative values; sorting is stable with a tiebreaker id.

## 4. Acceptance criteria (BA)
- **AC-060** An anonymous request to the catalog returns only `ACTIVE` listings, with drafts, suspended and
  archived listings absent even when they match the query.
- **AC-061** A keyword query matches title and description case-insensitively; a one-character query
  returns the unfiltered browse page rather than an error.
- **AC-062** Filters for category, sale mode and price range combine with AND semantics, and an invalid
  filter value returns `400 MARKETPLACE_INVALID_FILTER`.
- **AC-063** Pagination returns `page`, `size`, `totalElements`, `totalPages` and never more than 100 items;
  requesting `size=500` is capped to 100 and returns `size = 100` (RULE-603).
- **AC-064** Listing detail for an anonymous visitor contains no email or phone when the seller has not
  enabled contact sharing, contains no moderation data for any user, and has `canBid`/`canBuyNow` `false`.
- **AC-066** A `SOLD` or `EXPIRED` listing is absent from default catalog results but reachable by direct
  link with its final state and price.
- **AC-067** When the seller enables contact sharing, an anonymous listing detail returns `seller.contact`
  with email and phone; when the seller disables it, the next response returns `seller.contact = null`
  within 60 seconds. Suspension behavior is owned by FEAT-010 AC-112.
- **AC-214** Catalog sorting by `newest`, `ending_soon`, `price_asc` and `price_desc` returns a
  deterministic order with the documented tiebreaker; an unknown sort value returns `400
  MARKETPLACE_INVALID_FILTER` (FR-605, RULE-603).
- **AC-215** `postedFrom` and `postedTo` filter by the listing's publication timestamp with inclusive
  boundaries; an inverted range or an invalid date returns `400 MARKETPLACE_INVALID_FILTER`; the same
  filter state is preserved in the URL (FR-603, RULE-604).

- **AC-068** The catalog and listing detail render at 1280x800 and 360x800 with search, filters, sort, pagination, listing cards, multi-image gallery and price; the gallery shows thumbnails and opens a full-size view only when an image is clicked or activated, closes with Escape and restores focus; auction summary is added by FEAT-007; the catalog shows loading skeletons, an empty state and a no-results state with a clear-filters action; filter state is in the URL; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-069** A hidden or deleted listing renders the not-found page; an invalid filter shows a safe filter error with a clear action; the seller contact block shows email and phone only when `seller.contact` is present; anonymous action controls are replaced by a sign-in prompt without hiding the listing content.

## 5. Architecture and interface contracts (Architect)
Components: `catalog.api` (`CatalogController`), `catalog.application` (`SearchListings`, `GetListingDetail`),
`catalog.domain` (read projections), `catalog.infrastructure` (query repository using full-text search and
projections). Read-only module; no writes. Contracts: `contracts/api-v1.md` §7. Trust boundary: public
read; no personal data in projections. ADR-002 (FTS index), NFR-002 (query budgets). Auction, rating and
comment projections are added by FEAT-007, FEAT-008 and FEAT-014 respectively.

## 6. Persistence and migration (Database Expert)
`V005__catalog_search.sql`: generated `listing.search_vector` (`tsvector`), GIN index, partial indexes for
`status='ACTIVE'` newest, category and `published_at` range. Read-only queries; no schema change to existing
columns. Query plan reviewed for the proposed 50 000-listing volume. Auction, rating and comment
projections are added by later features.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/catalog/**`,
`backend/src/main/resources/db/migration/V005__catalog_search.sql`,
`frontend/src/features/catalog/{CatalogPage.tsx,ListingCard.tsx,SearchFilters.tsx,ListingDetailPage.tsx}`.
Steps: projection records; repository with criteria and FTS ranking; sort mapping; base detail assembly
with caller flags; frontend grid with filters in the URL query string; skeleton and empty states; gallery;
tests tagged `feature-006`. Auction, rating and comment panels are added by FEAT-007, FEAT-008 and
FEAT-014.
Discretion: ranking weights, filter UI layout, image gallery behaviour.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-601 | AC-060 | catalog with mixed statuses | only ACTIVE |
| TEST-602 | AC-061 | query "cam", "c" | matches / browse |
| TEST-603 | AC-062 | combined filters, bad filter | AND results / 400 |
| TEST-604 | AC-063 | size=500 | capped to 100, totals correct |
| TEST-605 | AC-064 | anonymous detail | no PII, flags false |
| TEST-607 | AC-066 | sold listing | hidden in list, visible by id |
| TEST-608 | AC-067 | toggle sharing | contact present then null within 60 s |
| TEST-610 | AC-068 | catalog/detail base at 1280x800 and 360x800 | search, filters, gallery, states, URL, axe clean |
| TEST-611 | AC-069 | hidden listing, invalid filter, contact block, anonymous actions | not-found, safe filter error, contact gating, sign-in prompt |
| TEST-612 | AC-067 | contact block with sharing on/off | contact present then null |
| TEST-613 | AC-214 | all four sort modes with tied values; unknown sort | deterministic tiebreaker; 400 |
| TEST-614 | AC-215 | posted range inclusive; inverted/invalid dates | included/excluded; 400; URL state preserved |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-006`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/catalog`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker, Node 20+.

## 9. Definition of done
AC-060…AC-069, AC-214 and AC-215 verified; checks pass; no blocker/major findings; query timings recorded
in the test log (not claimed as NFR-002 compliance without a load test); no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-002 answered 2026-12-11**: anonymous visitors browse and view detail only; bidding, buying and
contacting require an account, so `canBid`/`canBuyNow` are `false` for anonymous callers and the
"ask the seller" action redirects to login. **Q-006 answered**: seller contact details appear only when the
seller consented (AC-067). Rating display is delivered by FEAT-008 AC-152. Review: same-session QA pass,
not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-067, AC-068, AC-069.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/`, `/catalog`, `/catalog?query=...`, `/listings/:id`.
- **Layout and copy:** catalog with filter rail at desktop and bottom drawer at mobile; cards show image, title, price, seller display name and city; detail with 16:9 gallery, title, price, condition, category, description, seller summary and report action; auction, rating and comment panels are added by FEAT-007, FEAT-008 and FEAT-014; gallery shows thumbnails and the main image opens full size in a dialog only on click, with "Close full-size image"; "No listings match these filters." with "Clear filters"; "Ask the seller" for contact when sharing is off.
- **Components and tokens:** `ListingCard`, `ImageGallery`, `PriceDisplay`, `SearchFilters`, `Pagination`, `Skeleton`, `EmptyState`, `Alert`, `Badge`, `BannerSlot`.
- **Forms and validation:** search debounced; filters validated in the URL; price range in minor units; date range validated (`postedFrom ≤ postedTo`); invalid filter shows a filter alert; no free-text sort.
- **State matrix:** loading skeletons; empty catalog; no-results with filters; populated; sold/expired direct-link state; 404 hidden listing; 400 invalid filter; 429; 5xx retry; contact present/absent; anonymous vs authenticated action flags.
- **Accessibility and responsive:** card title is the link; gallery thumbnails keyboard operable; full-size image dialog has a close control, focus trap and focus restore; filters in a focus-trapped drawer on mobile; no horizontal overflow; axe clean.
- **Browser scenarios and evidence:** browse catalog; search and filter; clear filters; open detail with contact sharing on and off; open the gallery full-size view and close it with Escape; open a sold listing; open a hidden listing. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-067, AC-068, AC-069.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-067, AC-068 and AC-069.
- Any candidate change invalidates all previous reviews.
