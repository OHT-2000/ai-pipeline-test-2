# FEAT-005 — Listing authoring, media and publication

- Baseline / revision: `marketplace-v2-baseline-2` / r2
- Specification status: **ready** (Q-001 and Q-006 answered 2026-12-11; Q-018, Q-020 and Q-023
  answered 2026-12-13: local media volume, registration grants `SELLER`, max 8 images with primary and reorder)
- Business owner / source references: SRC-1 "place their products on sale", "picture upload",
  "product description", "product price"
- Depends on (FEAT IDs): FEAT-003, FEAT-002
- Requirement / RULE / NFR IDs: FR-501…FR-513, RULE-501…RULE-513, NFR-001, NFR-002, NFR-013, ADR-005,
  DB-007…DB-011

## 1. Business objective and boundaries (BA)
A seller must be able to describe a product, add pictures, set a price or auction terms, review it as a
draft and publish it to the catalog — or keep it private and archive it later.

Actors: seller (owner), moderator/admin (suspend only, FEAT-010), visitor (sees published listings only
through FEAT-006). In scope: draft create/update/delete, image upload intent/complete/attach/remove,
publication, archive, revision history, seller workspace list, category reference data.
Exclusions: search and detail rendering (FEAT-006), bidding (FEAT-007), moderation (FEAT-010), promoted
listings, bulk import, drafts sharing, scheduled publication.

## 2. Functional requirements and workflows (BA)
- **FR-501** A seller creates a draft with title, description, category, condition and sale mode.
- **FR-502** A seller edits a draft; every edit increments the version and is rejected when stale.
- **FR-503** A seller deletes a draft that has no order; images are removed from storage.
- **FR-504** A seller requests an upload intent for an image and completes it after uploading the bytes.
- **FR-505** A seller attaches ready media to their listing (max 8), sets one primary, and removes images.
- **FR-506** A seller publishes a draft; publication validates all rules and makes the listing `ACTIVE`.
- **FR-507** A seller archives an `ACTIVE` listing; it disappears from the catalog and cannot be republished.
- **FR-508** A seller lists their own listings filtered by status, paginated.
- **FR-509** A seller reads their own listing including private fields and moderation reason code.
- **FR-510** Editing an `ACTIVE` listing records a revision snapshot with a change summary.
- **FR-511** Uploads are rate limited and rejected when type, size or dimensions are invalid.
- **FR-512** Categories are exposed as public reference data (active only).
- **FR-513** Only a user holding `SELLER` may create, edit, publish or archive a listing; the owner check
  still applies.

Flows: create draft → upload intent → PUT bytes to storage → complete → attach → publish → active.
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
- **AC-040** Creating a draft returns `201`, status `DRAFT`, and the listing does not appear in the public
  catalog.
- **AC-041** Publishing a valid draft with one attached image returns `ACTIVE` and the listing becomes
  visible to anonymous catalog queries.
- **AC-042** Publishing a draft without an image returns `422 MARKETPLACE_LISTING_NOT_PUBLISHABLE` listing
  the missing prerequisite, and the listing stays `DRAFT`.
- **AC-043** A non-owner editing or archiving another seller's listing receives `403 MARKETPLACE_NOT_OWNER`;
  an admin receives the same for content edits.
- **AC-044** Updating with a stale `version` returns `409 MARKETPLACE_VERSION_CONFLICT` and does not modify
  the listing.
- **AC-045** A fixed-price listing with a price of 0 or above 1 000 000.00 EUR is rejected with
  `400 MARKETPLACE_INVALID_PRICE_TERMS`; an auction with `endsAt` beyond 30 days is rejected with
  `400 MARKETPLACE_INVALID_AUCTION_WINDOW`.
- **AC-046** Archiving an `ACTIVE` listing makes it `ARCHIVED`, removes it from catalog results, and a
  republish attempt returns `409 MARKETPLACE_INVALID_STATE_TRANSITION`.
- **AC-047** Uploading an SVG or a file larger than 5 MiB is rejected with
  `400 MARKETPLACE_UNSUPPORTED_IMAGE` or `413 MARKETPLACE_IMAGE_TOO_LARGE`, and no object is retained.
- **AC-048** Editing an `ACTIVE` listing creates exactly one revision row containing the previous snapshot
  and the actor; an auction with a bid rejects term changes with `409 MARKETPLACE_AUCTION_TERMS_LOCKED`.

- **AC-049** The seller workspace and listing editor render at 1280x800 and 360x800 with title, description, category, condition, sale mode, price or auction terms, multi-image uploader with reorder and primary selection and preview; the workspace shows draft/active/archived/suspended states; the editor shows character counters, a sticky save/publish bar on mobile, no horizontal overflow, and axe reporting no serious or critical violations.
- **AC-050** Publishing with a missing image, invalid price terms or an invalid auction window shows a field-level error summary that links to each field, preserves all entered values, moves focus to the summary, and disables the publish button while the request is in flight; a 409 version conflict shows a reload action and does not discard the draft.
- **AC-051** A user without the `SELLER` capability receives `403 MARKETPLACE_FORBIDDEN` from create, edit,
  publish and archive endpoints, and no listing row is written.
- **AC-052** A seller attaches up to eight images to one listing, reorders them and selects any attached
  image as primary; the ninth image is rejected with `400 MARKETPLACE_IMAGE_LIMIT_EXCEEDED` and not
  attached; the listing detail returns images in the saved order with exactly one primary, and the gallery
  renders thumbnails and opens the full-size image only on activation.

## 5. Architecture and interface contracts (Architect)
Components: `selling.api` (`ListingController`, `MediaController`, `CategoryController`),
`selling.application` (`CreateDraft`, `UpdateListing`, `PublishListing`, `ArchiveListing`, `DeleteDraft`,
`RequestUpload`, `CompleteUpload`, `AttachImage`, `RemoveImage`), `selling.domain` (`Listing`, `ListingImage`,
`Money`, `SaleMode`, `ListingStatus`), `selling.infrastructure` (JPA adapters, local media store,
image inspector). Contracts: `contracts/api-v1.md` §5–6. Trust boundary: upload tokens are short-lived and
scoped; storage keys are server-generated. Failure behaviour: storage unavailable → `503`, no partial DB
rows. ADR-005.

## 6. Persistence and migration (Database Expert)
`V004__selling.sql`: `category` (DB-007, seeded), `listing` (DB-008, price/description checks, version),
`media_upload` (DB-010), `listing_image` (DB-009, unique position and one primary per listing),
`listing_revision` (DB-011). Indexes for seller workspace and catalog base query. Transaction: publish
updates listing state and writes the revision in one transaction. Recovery: additive only.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/selling/**`,
`backend/src/main/resources/db/migration/V004__selling.sql`,
`frontend/src/features/listings/{SellerListingsPage.tsx,ListingEditorPage.tsx,ImageUploader.tsx}`,
`frontend/src/features/listings/listingSchema.ts`.
Steps: aggregates and invariants with `Result`; repositories; upload intent/complete with magic-byte and
dimension validation; attach/remove with primary handling; publish/archive state machine; revision writer;
controllers; frontend editor with autosave-free explicit save and version propagation; tests tagged
`feature-005`.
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
| TEST-509 | AC-048 | edit active; edit auction with bid | revision row; 409 |
| TEST-510 | AC-051 | user without SELLER creates/edits/publishes | 403, no listing row |
| TEST-511 | AC-052 | attach 8, reorder, change primary, attach 9th | order/primary persisted; 9th 400 |
Checks: `backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-005`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/listings`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`.
Prerequisites: JDK 21, Maven, Docker (PostgreSQL container) and a writable media volume, Node 20+.

## 9. Definition of done
AC-040…AC-052 verified; checks pass; no blocker/major findings; no orphaned media files in tests; no
spec/plan edits.

## 10. Open questions and review status (PM)
**Q-001 answered 2026-12-11**: the seller chooses auction or fixed price per listing. Auction
sub-parameters (optional reserve, optional buy-now, minimum increment, 1 h–30 days, no auto-extension, bids
final) remain proposed defaults A-09 and are confirmed by baseline approval. **Q-006 answered**: contact
sharing is account-level and does not change the listing aggregate, so no listing column is needed. Image
limits (RULE-510), Q-018 (local media volume), Q-020 (seller role) and Q-023 (max 8 images, primary, reorder) are answered.
Review: same-session
QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-049, AC-050.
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
