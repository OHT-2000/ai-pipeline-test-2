# FEAT-005 — Listing authoring, media and publication

- Baseline / revision: `marketplace-v2-baseline-4` / r7
- Specification status: **ready** (Q-001 and Q-006 answered 2026-12-11; Q-018, Q-020 and Q-023
  answered 2026-12-13: local media volume, registration grants `SELLER`, max 8 images with primary and reorder)
- Business owner / source references: SRC-1 "place their products on sale", "picture upload",
  "product description", "product price"; SRC-2 seller listing lifecycle; Q-023, Q-024, Q-025
- Depends on (FEAT IDs): FEAT-003, FEAT-002
- Requirement / RULE / NFR IDs: FR-501…FR-513, RULE-501…RULE-513, NFR-001, NFR-002, NFR-009, NFR-013, NFR-014, NFR-017, ADR-005,
  DB-008…DB-011; uses DB-007 `category` (owned by FEAT-004)

## 1. Business objective and boundaries (BA)
A seller must be able to describe a product, add pictures, set a price or auction terms, review it as a
draft and publish it to the catalog — or keep it private and archive it later.

Actors: seller (owner), moderator/admin (suspend only, FEAT-010), visitor (sees published listings only
through FEAT-006). In scope: draft create/update/delete, image upload/attach/remove,
publication, archive, revision history, seller workspace list, category reference data.
Exclusions: search and detail rendering (FEAT-006), bidding (FEAT-007), moderation (FEAT-010), promoted
listings, bulk import, drafts sharing, scheduled publication.

## 2. Functional requirements and workflows (BA)
- **FR-501** A seller creates a draft with title, description, category, condition and sale mode.
- **FR-502** A seller edits a draft; every edit increments the version and is rejected when stale.
- **FR-503** A seller deletes a draft that has no order; images are removed from storage.
- **FR-504** A seller uploads an image with `POST /api/v1/media/uploads` using multipart form data; the
  validated file is stored under the local media root and the response returns `status=READY` with a
  server-generated `mediaId`.
- **FR-505** A seller attaches a `READY` media item to their listing (max 8), sets one primary, and removes
  images.
- **FR-506** A seller publishes a draft; publication validates all rules and makes the listing `ACTIVE`.
- **FR-507** A seller archives an `ACTIVE` listing; it disappears from the catalog and cannot be republished.
- **FR-508** A seller lists their own listings filtered by status, paginated.
- **FR-509** A seller reads their own listing including private fields and moderation reason code.
- **FR-510** Editing an `ACTIVE` listing records a revision snapshot with a change summary.
- **FR-511** Uploads are rate limited and rejected when type, size or dimensions are invalid.
- **FR-512** Categories are exposed as public reference data (active only).
- **FR-513** Only a user holding `SELLER` may create, edit, publish or archive a listing; the owner check
  still applies.

Flows: create draft → multipart upload → attach ready media → publish → active.
Failure flows: publish without image → `422` with prerequisites; stale version → `409`; not owner →
`403`; unsupported image → `400`; oversized → `413`.

## 3. Business rules and edge cases (BA)
RULE-501 (content), RULE-502 (price terms), RULE-503 (auction window), RULE-504 (publication
prerequisites), RULE-505 (state machine), RULE-506 (edit authority), RULE-507 (auction terms locked after
a bid), RULE-508 (concurrency), RULE-509 (retention vs. orders), RULE-510 (image acceptance), RULE-511
(upload authorization), RULE-512 (image lifecycle), RULE-513 (seller capability).

Edge cases: image completed but never attached is garbage-collected after 24 h; attaching another user's
media → `404 MARKETPLACE_MEDIA_NOT_FOUND`; deleting the primary promotes the next image by position;
changing sale mode on a draft replaces the term object and drops the other; publishing an auction whose
`endsAt` is now in the past → `400 MARKETPLACE_INVALID_AUCTION_WINDOW`; archiving a listing with a pending
order is refused (`409`).

## 4. Acceptance criteria (BA)
- **AC-040** Creating a draft returns `201`, status `DRAFT`, and the owner's listing list includes it with
  status `DRAFT`; anonymous catalog visibility is tested in FEAT-006.
- **AC-041** Publishing a valid draft with one attached image returns `ACTIVE` and the owner's listing list
  shows `ACTIVE`; anonymous catalog visibility is tested in FEAT-006 AC-060.
- **AC-042** Publishing a draft without an image returns `422 MARKETPLACE_LISTING_NOT_PUBLISHABLE` listing
  the missing prerequisite, and the listing stays `DRAFT`.
- **AC-043** A non-owner editing or archiving another seller's listing receives `403 MARKETPLACE_NOT_OWNER`;
  an admin receives the same for content edits.
- **AC-044** Updating with a stale `version` returns `409 MARKETPLACE_VERSION_CONFLICT` and does not modify
  the listing.
- **AC-045** A fixed-price listing with a price of 0 or above 1 000 000.00 EUR is rejected with
  `400 MARKETPLACE_INVALID_PRICE_TERMS`; an auction with `endsAt` beyond 30 days is rejected with
  `400 MARKETPLACE_INVALID_AUCTION_WINDOW`.
- **AC-046** Archiving an `ACTIVE` listing makes it `ARCHIVED`, the owner's listing list shows the new
  state, and a republish attempt returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`; catalog removal is
  tested in FEAT-006 AC-060.
- **AC-047** Uploading an SVG or a file larger than 5 MiB is rejected with
  `400 MARKETPLACE_UNSUPPORTED_IMAGE` or `413 MARKETPLACE_IMAGE_TOO_LARGE`, and no object is retained.
- **AC-203** A valid PNG or JPEG upload returns `201` with a server-generated `mediaId`, `status=READY`
  and the stored object under the local media root; the media item is not attached until the seller
  attaches it to a listing (FR-504).
- **AC-048** Editing an `ACTIVE` listing creates exactly one revision row containing the previous snapshot
  and the actor; auction term locking after a bid is tested in FEAT-007 AC-216.

- **AC-049** The seller workspace and listing editor render at 1280x800 and 360x800 with title, description, category, condition, sale mode, price or auction terms, multi-image uploader with reorder and primary selection and preview; the workspace shows draft/active/archived/suspended states; the editor shows character counters, a sticky save/publish bar on mobile, no horizontal overflow, and axe reporting no serious or critical violations.
- **AC-050** Publishing with a missing image, invalid price terms or an invalid auction window shows a field-level error summary that links to each field, preserves all entered values, moves focus to the summary, and disables the publish button while the request is in flight; a 409 version conflict shows a reload action and does not discard the draft.
- **AC-051** A user without the `SELLER` capability, created only by the explicit test fixture (Q-027),
  receives `403 MARKETPLACE_FORBIDDEN` from create, edit, publish and archive endpoints, and no listing row
  is written.
- **AC-052** A seller attaches up to eight images to one listing, reorders them and selects any attached
  image as primary; the ninth image is rejected with `400 MARKETPLACE_IMAGE_LIMIT_EXCEEDED` and not
  attached; the owner's listing response returns images in the saved order with exactly one primary.
  Public gallery behavior is tested in FEAT-006 AC-068.
- **AC-177** A seller can delete a `DRAFT` listing with no order history (`204`); deleting an `ACTIVE` or
  `ARCHIVED` listing returns `409 MARKETPLACE_INVALID_STATE_TRANSITION` (FR-503).
- **AC-178** A seller exceeding the image-upload limit receives `429 MARKETPLACE_RATE_LIMITED` with
  `Retry-After`; no media row or stored object is created (FR-511).
- **AC-179** Archiving a listing with an `AWAITING_PAYMENT` or `PAID` order returns `409
  MARKETPLACE_LISTING_HAS_ACTIVE_ORDER` and leaves the listing `ACTIVE`; archiving after cancellation or
  expiry succeeds (RULE-509).
- **AC-209** Creating or updating a draft with a title outside 5–120 characters, a description outside
  20–4000 characters, a missing category, an invalid condition or an invalid sale mode returns `400
  MARKETPLACE_VALIDATION_FAILED`; no draft row is written or changed (FR-501, RULE-501).
- **AC-210** Auction term validation rejects a reserve below start price, a buy-now price below
  `startPrice + minIncrement`, a buy-now price below the reserve, a minimum increment outside 1–100 000
  and a window outside 1 hour–30 days with `400 MARKETPLACE_INVALID_PRICE_TERMS` or
  `MARKETPLACE_INVALID_AUCTION_WINDOW`; no listing is written or changed (FR-501, FR-502, FR-506,
  RULE-502, RULE-503).
- **AC-211** An image outside 400×400–6000×6000 pixels, a file whose magic bytes do not match its declared
  type, or a WebP file that passes the supported-type rules is handled as specified: the first two are
  rejected with `400 MARKETPLACE_UNSUPPORTED_IMAGE`, the WebP is accepted, and no rejected object is
  retained; the server-generated storage path contains no client filename or path segments (FR-504,
  FR-511, RULE-510, RULE-512).
- **AC-212** An unattached `READY` media item is deleted from storage by the 24-hour garbage-collection job;
  deleting a draft deletes its attached image objects and rows; a detached image is deleted after the next
  run; the job never deletes media attached to another listing or owned by another user (FR-503, RULE-512).
- **AC-213** Changing a listing's sale mode between fixed price and auction succeeds before the first bid
  and clears the terms for the other mode; after the first bid, changing the sale mode returns
  `409 MARKETPLACE_AUCTION_TERMS_LOCKED` and leaves the mode and terms unchanged (FR-502, FR-510, RULE-507).
- **AC-165** A seller lists and reads only their own listings with status filtering and pagination; an
  unrelated user receives `404`; `GET /categories` returns the seeded active categories to anonymous
  callers.

## 5. Architecture and interface contracts (Architect)
Components: `selling.api` (`ListingController`, `MediaController`, `CategoryController`),
`selling.application` (`CreateDraft`, `UpdateListing`, `PublishListing`, `ArchiveListing`, `DeleteDraft`,
`UploadMedia`, `AttachImage`, `RemoveImage`, `CollectOrphanMedia`), `selling.domain` (`Listing`,
`ListingImage`, `Money`, `SaleMode`, `ListingStatus`), `selling.infrastructure` (JPA adapters, local media
store, image inspector, scheduled media garbage collector).
Contracts: `contracts/api-v1.md` §5–6. Trust boundary: uploads are authenticated and scoped to the owner;
storage paths are server-generated. Failure behaviour: storage unavailable → `503`, no partial DB rows.
ADR-005. Image order is changed with `PATCH /listings/{id}/images/{imageId}` `{position}`.

## 6. Persistence and migration (Database Expert)
`V004__selling.sql`: `category` seed (DB-007; the table is created by FEAT-004 in V003), `listing`
(DB-008, price/description checks, version), `auction` (DB-012, terms and window checks), `media_upload`
(DB-010), `listing_image` (DB-009, unique position and one primary per listing), `listing_revision`
(DB-011). Indexes for seller workspace and catalog base query. Transaction: publish updates listing
state and writes the revision in one transaction. Recovery: additive only. FEAT-007 adds the bid table,
the high-bid foreign key and close logic in V007.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/selling/**`,
`backend/src/main/resources/db/migration/V004__selling.sql`,
`frontend/src/features/listings/{SellerListingsPage.tsx,ListingEditorPage.tsx,ImageUploader.tsx}`,
`frontend/src/features/listings/listingSchema.ts`.
Steps: aggregates and invariants with `Result`; repositories; multipart upload with magic-byte and
dimension validation; attach/remove with primary handling; publish/archive state machine; revision writer;
scheduled orphan-media collector with owner/attachment guards; controllers; frontend editor with
autosave-free explicit save and version propagation; tests tagged `feature-005`.
Discretion: image library, exact upload progress UI, category selector presentation.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-501 | AC-040 | create draft | 201 DRAFT, hidden |
| TEST-502 | AC-041 | publish with image | ACTIVE, visible |
| TEST-503 | AC-042 | publish without image | 422, stays DRAFT |
| TEST-504 | AC-043 | non-owner edit/archive | 403 |
| TEST-505 | AC-044 | stale version | 409 |
| TEST-506 | AC-045 | invalid price / window | 400 codes |
| TEST-507 | AC-046 | archive then republish | ARCHIVED, 409 |
| TEST-508 | AC-047 | SVG and 6 MiB upload | 400 / 413, no object |
| TEST-519 | AC-203 | valid PNG/JPEG upload | 201 READY, mediaId, object stored, unattached |
| TEST-509 | AC-048 | edit active | exactly one revision row with snapshot and actor |
| TEST-510 | AC-051 | fixture user without SELLER creates/edits/publishes | 403, no listing row |
| TEST-511 | AC-052 | attach 8, reorder, change primary, attach 9th | order/primary persisted; 9th 400 |
| TEST-512 | AC-049 | seller workspace/editor at 1280x800 and 360x800 | fields, uploader, states, sticky bar, axe clean |
| TEST-513 | AC-050 | publish validation/version conflict | linked summary, preserved values, focus, reload |
| TEST-515 | AC-165 | seller list/filter/page; foreign read; categories | own rows only; 404; seeded categories |
| TEST-516 | AC-177 | delete draft; delete active/archived | 204 / 409; draft row removed |
| TEST-517 | AC-178 | exceed upload limit | 429 with Retry-After; no media row or object |
| TEST-518 | AC-179 | archive with active order, then after cancel/expiry | 409 then 200; listing ACTIVE then ARCHIVED |
| TEST-520 | AC-209 | invalid title/description/category/condition/sale mode | 400 MARKETPLACE_VALIDATION_FAILED; no write |
| TEST-521 | AC-210 | reserve < start; buy-now < start+increment; buy-now < reserve; bad increment/window | 400 INVALID_PRICE_TERMS / INVALID_AUCTION_WINDOW; no write |
| TEST-522 | AC-211 | 399×400, 6001×6000, spoofed magic bytes, valid WebP, traversal filename | 400 / 400 / 400 / accepted / server path only |
| TEST-523 | AC-212 | run GC over unattached, draft-deleted, detached and foreign media | owned orphans removed; foreign/attached retained |
| TEST-524 | AC-213 | switch sale mode before first bid and after first bid | before succeeds and clears terms; later 409, terms unchanged |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-005`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/listings`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker (PostgreSQL container) and a writable media volume, Node 20+.

## 9. Definition of done
AC-040…AC-052, AC-165, AC-177…AC-179, AC-203 and AC-209…AC-213 verified; checks pass; no blocker/major
findings; no orphaned media files in tests; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-001 answered 2026-12-11**: the seller chooses auction or fixed price per listing. Auction
sub-parameters (optional reserve, optional buy-now, minimum increment, 1 h–30 days, no auto-extension, bids
final) are approved defaults A-09 confirmed by baseline-4. **Q-006 answered**: contact
sharing is account-level and does not change the listing aggregate, so no listing column is needed. Image
limits (RULE-510), Q-018 (local media volume), Q-020 (seller role) and Q-023 (max 8 images, primary, reorder) are answered.
Review: same-session
QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-049, AC-050.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** `/sell`, `/sell/new`, `/sell/:id/edit`; image uploader inside the editor.
- **Layout and copy:** workspace list with status tabs "Draft", "Active", "Archived", "Suspended"; editor two columns at >=1024 px (fields 7/12, preview 5/12), single column on mobile; headings "Create a listing", "Edit listing"; primary "Publish listing", secondary "Save draft", danger "Archive listing".
- **Components and tokens:** `FormField`, `Input`, `Textarea`, `Select`, `RadioGroup`, `MoneyInput`, `DateTimeInput`, `FileUploader`, `ImageGallery`, `Button`, `Alert`, `ErrorSummary`, `ConfirmDialog`, `Breadcrumbs`.
- **Forms and validation:** title 5-120 with counter; description 20-4000 plain text; category required; condition and sale mode radio groups; fixed price or auction terms with cross-field validation; end time 1 h-30 days; images JPEG/PNG/WebP <=5 MiB, 400x400-6000x6000, max 8, one primary; validation on blur then submit; preserved values.
- **State matrix:** loading; empty workspace; populated; upload idle/uploading/ready/error; draft; active with revision; archived read-only; suspended with reason; publish prerequisites 422; invalid price/window 400; stale version 409 with reload; 403 not owner; 5xx; unsaved-changes dialog.
- **Accessibility and responsive:** labelled controls, error summary focus, image alt/preview names, 44 px targets, sticky action bar not covering inputs, reflow at 320 px, axe clean.
- **Browser scenarios and evidence:** create a draft; upload an image; publish without an image; publish a valid listing; trigger a stale version; archive with confirmation. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-049, AC-050.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-049 and AC-050.
- Any candidate change invalidates all previous reviews.
