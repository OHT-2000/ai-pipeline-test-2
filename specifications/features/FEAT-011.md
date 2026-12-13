# FEAT-011 — Marketing banner module

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (Q-008 answered 2026-12-11; Q-018 and Q-021 answered 2026-12-13:
  local media volume, aggregate anonymous total-click cap)
- Business owner / source references: SRC-1 "basic marketing web banner module", "telemetry metrics";
  SRC-2 banner administration; Q-008, Q-021
- Depends on (FEAT IDs): FEAT-004, FEAT-002, FEAT-006
- Requirement / RULE / NFR IDs: FR-1101…FR-1107, RULE-1101…RULE-1107, NFR-001, NFR-009, ADR-005, DB-022,
  DB-023

## 1. Business objective and boundaries (BA)
Marketing needs to promote campaigns on the marketplace without a content-management system. An admin
schedules an image with a link for a defined slot and period; the platform shows it and counts impressions
and clicks in aggregate, without tracking individuals.

Actors: admin (manages banners), visitor/user (sees banners). In scope: admin CRUD with soft delete,
scheduling window, slot resolution and ordering, public serving, impression and click counting, per-day
statistics for admins, accessibility metadata.
Exclusions: third-party ad networks, targeting/segmentation, A/B testing, personalization, per-user
tracking, click fraud detection, A/B statistics significance.

## 2. Functional requirements and workflows (BA)
- **FR-1101** An admin creates a banner with title, image, alt text, https target, slot, window, active flag,
  priority and an optional `maxClicks` cap.
- **FR-1102** An admin edits or soft-deletes a banner; deleted banners stop serving but keep statistics.
- **FR-1103** The public endpoint returns banners for a slot that are active, inside their window and below
  their `maxClicks` cap (when set), ordered by priority.
- **FR-1104** Rendering a banner records one impression for the current UTC day.
- **FR-1105** Clicking a banner records one click and redirects to the target with `302`.
- **FR-1106** An admin reads daily impression and click statistics for a date range.
- **FR-1107** Once a banner reaches `maxClicks`, it is not served again but remains visible in admin with its
  statistics.

Flows: admin creates banner → visitor loads home → banner served → impression counted → click → counted and
redirected. Failure: inactive/out-of-window banner not served (empty list); unknown slot → `400`; invalid
target or missing alt text → `400`; non-admin management → `403`.

## 3. Business rules and edge cases (BA)
RULE-1101 (slots and ordering), RULE-1102 (admin-only), RULE-1103 (window), RULE-1104 (target and alt
text), RULE-1105 (measurement, no identifiers), RULE-1106 (soft delete).

Edge cases: two banners with the same priority are ordered newest first; an impression for a banner that
became inactive between fetch and render is ignored (`404`); clicks on an expired banner return `404` rather
than redirecting; statistics are idempotent per day (increments, not overwrite); a banner image deleted from
storage makes the banner unservable and it is excluded from the response; `HOME_HERO` returns at most one
banner even if several are active.

## 4. Acceptance criteria (BA)
- **AC-120** An admin creating a valid banner receives `201`, and `GET /api/v1/banners?slot=HOME_HERO`
  returns it for an anonymous visitor while the window is active.
- **AC-121** A `USER` or `MODERATOR` calling any `/api/v1/admin/banners` endpoint receives `403
  MARKETPLACE_FORBIDDEN`.
- **AC-122** A banner that is inactive, not yet started, or already ended is not returned by the public
  endpoint; a `HOME_HERO` request returns at most one banner.
- **AC-123** An impression request increments that banner's impression count for the current UTC day by
  exactly one and sets no cookie; a click request returns `302` with the target `Location` and increments the
  click count by exactly one.
- **AC-124** A banner with an `http://` target, a non-https URL, or alt text shorter than 5 characters is
  rejected with `400 MARKETPLACE_VALIDATION_FAILED`.
- **AC-125** Soft-deleting a banner removes it from public responses while its historical daily statistics
  remain readable by an admin.
- **AC-128** A banner with `maxClicks = 10` stops being returned by the public endpoint after the tenth
  counted click, and an eleventh click request returns `404` without a redirect.
- **AC-223** `GET /admin/banners/{id}/stats?from=&to=` returns one row per UTC day in the inclusive range
  with impressions and clicks, including zero days; an inverted or invalid range returns `400
  MARKETPLACE_INVALID_FILTER` (FR-1106, RULE-1105).
- **AC-224** The public slot returns banners ordered by ascending `priority` (lowest value first), with
  newest-first as the tiebreaker; `HOME_HERO` returns at most one and the other slots at most three;
  inactive, out-of-window, soft-deleted and cap-reached banners are excluded (FR-1103, FR-1107, RULE-1101,
  RULE-1103, RULE-1106, RULE-1107).

- **AC-126** The home, catalog and detail banner slots and the admin banner list/editor render at 1280x800 and 360x800 with image, alt text, target, slot, schedule and active state; the public slot renders nothing when no banner is active and at most one HOME_HERO; the admin editor shows validation and a preview; there is no horizontal overflow; axe reports no serious or critical violations.
- **AC-127** A banner with an invalid target, short alt text or a bad window shows field-level errors and preserves values; a 403 shows the no-access state; a 409 version conflict offers reload; a deleted banner disappears from the public slot after the next fetch.

## 5. Architecture and interface contracts (Architect)
Components: `marketing.api` (`BannerController`, `AdminBannerController`), `marketing.application`
(`CreateBanner`, `UpdateBanner`, `DeleteBanner`, `ListServingBanners`, `RecordImpression`, `RecordClick`,
`GetBannerStats`), `marketing.domain` (`Banner`, `BannerSlot`, `DailyStatistic`), `marketing.infrastructure`
(repositories, local media store). Contracts: `contracts/api-v1.md` §12. Trust boundary: management is
admin-only; public endpoints are anonymous and identifier-free. Failure behaviour: counting failures are
logged and never block the redirect. ADR-005 (local media), ADR-010 (no personal tracking).

## 6. Persistence and migration (Database Expert)
`V010__banners.sql`: `banner` (DB-022, window/target/alt checks, soft delete, version, nullable
`max_clicks`), `banner_daily_stat` (DB-023, PK banner/date). Counting uses `INSERT … ON CONFLICT DO UPDATE
SET impressions = impressions + 1`. Index `(slot, active, starts_at, ends_at)` for serving. No backfill.

## 7. Implementation design (Tech Lead)
Proposed paths: `backend/src/main/java/com/marketplace/marketing/**`,
`backend/src/main/resources/db/migration/V010__banners.sql`,
`frontend/src/features/banners/{BannerAdminPage.tsx,BannerSlot.tsx}`, `frontend/src/features/admin/`.
Steps: banner aggregate with window validation; slot resolution query; impression/click counters; redirect
controller; admin CRUD with image attach; statistics query; frontend slot component with lazy impression
call and accessible link; tests tagged `feature-011`.
Discretion: impression de-duplication within a single page view, cache headers on public responses.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-1101 | AC-120 | create banner, read slot | 201, served |
| TEST-1102 | AC-121 | user/moderator admin call | 403 |
| TEST-1103 | AC-122 | inactive/future/expired banners | not served, max 1 hero |
| TEST-1104 | AC-123 | impression, click | +1 each, 302, no cookie |
| TEST-1105 | AC-124 | http target, short alt text | 400 |
| TEST-1106 | AC-125 | soft delete then stats | not served, stats kept |
| TEST-1107 | AC-128 | click to `maxClicks` then one more | not served; 404, no redirect |
| TEST-1108 | AC-126 | banner admin/public at 1280x800 and 360x800 | validation, alt text, empty slot, axe clean |
| TEST-1109 | AC-127 | 400/403/409/413/503 and cap | mapped messages, preserved form, focus alert |
| TEST-1110 | AC-223 | stats range with zero days; inverted range | one row per day; 400 |
| TEST-1111 | AC-224 | multiple banners with priorities/ties; inactive/cap/soft-deleted | ascending priority then newest; excluded; max one hero, three others |
Checks: `frontend-lint` = `npm --prefix frontend run lint`;
`backend-tests` = `mvn -B -f backend/pom.xml test -Dgroups=feature-011`;
`frontend-tests` = `npm --prefix frontend run test -- --run src/features/banners`;
`frontend-typecheck` = `npm --prefix frontend run typecheck`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-browser` = `npm --prefix frontend run test:e2e`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`backend-deps` = `mvn -B -f backend/pom.xml org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7`;
`backend-static` = `mvn -B -f backend/pom.xml verify -DskipTests`;
`backend-regression` = `mvn -B -f backend/pom.xml test -Dgroups=regression`.
Prerequisites: JDK 21, Maven, Docker (PostgreSQL) and a writable media volume, Node 20+.

## 9. Definition of done
AC-120…AC-128, AC-223 and AC-224 verified; checks pass; no blocker/major findings; no cookie or identifier
stored; no spec/plan edits.

## 10. Open questions and review status (PM)
**Q-008 answered 2026-12-11**: admin CRUD, 3 slots, scheduling and aggregated impressions/clicks with no
cookies or identifiers. **Q-021 answered 2026-12-13**: optional aggregate `maxClicks` cap stops serving after total anonymous
clicks reach the cap; no user identifier, cookie, fingerprint or per-user deduplication is stored.
AC-120…AC-125 and AC-128 stand; no third-party ad tags, so no additional privacy assessment is required.
**Q-018 answered 2026-12-13**: banner images use the same local `MEDIA_ROOT` volume and relative paths. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`.
- **UX acceptance IDs:** AC-126, AC-127.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** public `BannerSlot` on `/`, `/catalog`, `/listings/:id`; `/admin/banners`, `/admin/banners/new`, `/admin/banners/:id/edit`, `/admin/banners/:id/stats`.
- **Layout and copy:** hero 16:9 with a text overlay only if supplied in the image; side/detail slots 3:2; admin list with preview, slot, window, active, priority and click cap; editor fields Title, Image, Alt text, Target URL, Slot, Starts, Ends, Active, Priority, Max clicks (optional); copy "Alt text describes the campaign for screen-reader users." and "After the click cap is reached the banner stops showing."
- **Components and tokens:** `BannerSlot`, `Card`, `FormField`, `Input`, `DateTimeInput`, `Select`, `Checkbox`, `FileUploader`, `Button`, `Alert`, `ErrorSummary`, `DataTable`.
- **Forms and validation:** title required, https target <=2048, alt text 5-200, end after start, max clicks positive integer or empty, image validated by RULE-510; preview updates on selection; preserved values on failure.
- **State matrix:** slot loading/empty/populated/error; admin list loading/empty/populated; editor create/edit; 400 validation; 403; 404; 409; 429; 5xx; success.
- **Accessibility and responsive:** banner image alt text, no text baked into UI controls, slots do not shift layout, admin table cards at 360 px, axe clean.
- **Browser scenarios and evidence:** public home with and without a banner; admin creates a banner; invalid target; deletes a banner; sets a click cap and reaches it. Capture desktop and mobile screenshots and inspect them.
- **AC links:** AC-126, AC-127.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-126 and AC-127.
- Any candidate change invalidates all previous reviews.
