# FEAT-002 — Frontend application shell, routing and API client

- Baseline / revision: `marketplace-v2-baseline-4` / r5
- Specification status: **ready** (content complete; Direction A approved 2026-12-13; baseline-4 candidate pending Product Owner approval)
- Business owner / source references: SRC-1 ("React TS for frontend", "human readable code")
- Depends on (FEAT IDs): none
- Requirement / RULE / NFR IDs: FR-201…FR-207, RULE-101, RULE-603, NFR-003, NFR-009, NFR-010, NFR-014, NFR-018, ADR-008, ADR-014

## 1. Business objective and boundaries (BA)
Every user-facing feature needs one application shell: layout, navigation, routing, authentication state
display, error presentation and a single typed API client. This feature delivers that shell so later
features add pages without inventing structure.

In scope: Vite + React + TypeScript project, router with public/protected/role-gated routes, layout with
header/footer, auth context placeholder, TanStack Query client, API client with problem+json mapping,
error boundary and toast/banner components, design tokens, accessibility baseline, test setup with MSW.

Exclusions: no business pages (catalog, listing, bidding, admin) beyond placeholders; no real
authentication logic (FEAT-003 provides the endpoints); no SSR.

## 2. Functional requirements and workflows (BA)
- **FR-201** The SPA builds to static assets and is served at `/` with deep-link fallback to `index.html`.
- **FR-202** The shell owns the route table and placeholders for every route in
  `specifications/ux-ui/navigation.md` section 2, including `/`, `/catalog`, `/listings/:id`, `/login`,
  `/register`, `/forgot-password`, `/reset-password`, `/sell`, `/account`, `/orders`, `/inquiries`,
  `/moderation`, `/admin`, `/privacy` and `*`. Protected routes redirect anonymous users to `/login`
  with a `returnTo` parameter.
- **FR-203** Role-gated routes (`/moderation`, `/admin`) are unreachable for users without the role and show
  a "no access" page; the server remains the enforcement point.
- **FR-204** The API client sends `Authorization: Bearer` when an access token exists, sends
  `X-Correlation-Id`, refreshes once on `401` and retries the original request, and never loops.
- **FR-205** Every `problem+json` response becomes an `ApiError { code, status, message, violations }`;
  the UI shows the message for the `code` and falls back to a generic message for unknown codes.
- **FR-206** Header shows public actions for anonymous users (Browse, Log in, Register) and account
  actions plus role-conditional links for authenticated users.
- **FR-207** An unexpected render error shows a recoverable error page, not a blank screen.

Flows: anonymous visit → home renders banner slot placeholder and catalog link; authenticated visit →
header shows account menu; expired access token → single refresh → retry; refresh fails → redirect to
login and clear client state.

## 3. Business rules and edge cases (BA)
RULE-101 (error shape), RULE-603 (pagination contract used by list pages). Edge cases: unknown route →
not-found page; `returnTo` must be a same-origin relative path (open-redirect protection); API down →
banner "service unavailable" with retry; unknown error code → generic message plus correlation id shown
for support.

## 4. Acceptance criteria (BA)
- **AC-010** `npm run build`, `npm run lint` and `npm run typecheck` succeed with no errors.
- **AC-011** An unknown route renders the not-found page with a link home and no console error.
- **AC-012** A mocked `409 MARKETPLACE_BID_TOO_LOW` response renders the mapped message and exposes the
  code and correlation id in the error detail area; an unmapped code renders the generic message.
- **AC-013** Anonymous users see Browse/Log in/Register; a `SELLER` sees Sell; a user with `MODERATOR`
  sees the moderation link and not the admin link; an `ADMIN` sees both.
- **AC-014** A `401` on a data request triggers exactly one refresh call and one retry; a second `401`
  redirects to `/login` without further refresh attempts.
- **AC-015** Home and login pages pass automated axe accessibility checks with no serious or critical
  violations at 360 px and 1280 px widths.

- **AC-016** The application shell renders the header, skip link, main landmark and footer at 1280x800 and 360x800 with no horizontal overflow; anonymous, USER, SELLER, MODERATOR and ADMIN variants show exactly the actions in `specifications/ux-ui/navigation.md` section 3. FEAT-002 owns only the static login shell; FEAT-003 adds authentication behavior.
- **AC-166** Every interactive shell element is keyboard reachable in a logical order, has a visible focus ring, and the skip link moves focus to the main landmark without a keyboard trap (NFR-009).
- **AC-167** Light and dark themes apply without a flash of the wrong theme, and `border-control` and focus-ring contrast meet at least 3:1 on both themes (NFR-018).
- **AC-017** An unknown route renders the not-found page with a link home, a render exception renders a recoverable error page rather than a blank screen, and a dependency failure renders a persistent retry banner; the error page shows a safe message and the correlation id, and focus moves to the page heading.
- **AC-202** A deep link such as `/catalog/123` reloads `index.html`; an anonymous visit to a protected route redirects to `/login` with `returnTo`; a role-gated route opened without the role shows the no-access page while the server still returns `403` (FR-201, FR-202, FR-203).

## 5. Architecture and interface contracts (Architect)
Components: `frontend/src/app` (router, providers, layout), `frontend/src/lib/apiClient.ts`,
`frontend/src/lib/errors.ts`, `frontend/src/components` (header, footer, error boundary, banners),
`frontend/src/features/*` placeholders. Consumes `contracts/api-v1.md` §2–3 and
`contracts/error-codes.md`. Trust boundary: tokens held in memory only; refresh cookie is HttpOnly and
never read by JS. CSP is `script-src 'self'`; the theme bootstrap is external. ADR-008 (React SPA),
ADR-014 (frontend primitives, icons, fonts and CSP-safe theme bootstrapping).

## 6. Persistence and migration (Database Expert)
N/A — the shell stores no server data. Client-side persistence limited to non-sensitive UI preferences in
`localStorage` (e.g. last sort order); no tokens, no personal data.

## 7. Implementation design (Tech Lead)
Proposed paths: `frontend/package.json`, `vite.config.ts`, `tsconfig.json`, `eslint.config.js`,
`src/main.tsx`, `src/app/{router.tsx,providers.tsx,layout.tsx}`, `src/lib/{apiClient.ts,errors.ts}`,
`src/components/**`, `src/test/setup.ts`, `src/test/server.ts` (MSW), `infra/nginx.conf` fallback rule.
Steps: scaffold Vite; add router and layouts; implement `apiClient` with single-flight refresh; add error
boundary and toast; add design tokens including `border-control`, `surface-sunken`, `surface-raised` and
`rating-empty`; add `PasswordInput`; wire MSW and axe; add token-contrast and error-map tests; add npm
scripts `lint`, `typecheck`, `test`, `build` and `test:e2e` (Playwright). Use the approved Radix UI
headless primitives, Lucide outline icons and self-hosted Inter font from ADR-014. The theme bootstrap is
an external `public/theme-init.js` loaded before the app bundle; no inline script is allowed.
Discretion: component library composition, toast implementation, exact placeholder copy.

## 8. Test plan and gates (Tech Lead / QA)
| TEST ID | AC | Input | Expected |
|---|---|---|---|
| TEST-201 | AC-010 | run build/lint/typecheck | exit 0 |
| TEST-202 | AC-011 | navigate `/nope` | not-found page |
| TEST-203 | AC-012 | mocked 409 and unknown code | mapped/generic message |
| TEST-204 | AC-013 | render header for anonymous, USER, SELLER, MODERATOR, ADMIN | expected links |
| TEST-205 | AC-014 | 401 then refresh 401 | one refresh, then redirect |
| TEST-206 | AC-015 | axe on home/login | no serious/critical |
| TEST-207 | AC-167 | token contrast check | `border-control` >=3:1; focus >=3:1 on both themes |
| TEST-208 | AC-012 | fixture with an unmapped code | generic safe message + correlation id |
| TEST-209 | AC-017 | unknown route, forced render error, mocked 503 | not-found, recoverable error, retry banner; focus heading |
| TEST-210 | AC-016 | render shell at 1280x800 and 360x800 for five role variants | exact navigation actions; no horizontal overflow |
| TEST-211 | AC-166 | keyboard-only traversal and skip link | logical order, visible focus, no trap, main focus |
| TEST-212 | AC-202 | deep link reload; anonymous protected route; missing role | index fallback; `/login?returnTo`; no-access + 403 |
Checks: `frontend-lint` = `npm --prefix frontend run lint`; `frontend-typecheck` =
`npm --prefix frontend run typecheck`; `frontend-tests` = `npm --prefix frontend run test -- --run src/app src/components`;
`frontend-build` = `npm --prefix frontend run build`;
`frontend-deps` = `npm --prefix frontend audit --audit-level=high`;
`frontend-browser` = `npm --prefix frontend run test:e2e`.
Prerequisites: Node 20+ and `npm ci` (available here); no backend needed (MSW).

## 9. Definition of done
AC-010…AC-017, AC-166, AC-167 and AC-202 verified; all six checks pass; token-contrast, unmapped-error-code and browser tests pass;
no blocker/major findings; no specification or plan edits.

## 10. Open questions and review status (PM)
No blocking question. Branding is an assumption (A-02). Direction A (`Refined Marketplace`) was
approved by the Product Owner on 2026-12-13; baseline-4 is a candidate pending Product Owner approval. The FEAT-002 prerequisites
are resolved by ADR-014: Radix UI primitives, Lucide icons, self-hosted Inter and an external CSP-safe
theme bootstrap. Review: same-session QA pass, not independent.

## 11. UX/UI specification (UX expert)

- **UI impact:** `ui_required = true`. This is the UI foundation for every later UI feature.
- **UX acceptance IDs:** AC-011, AC-012, AC-013, AC-015, AC-016, AC-017, AC-166, AC-167, AC-202.
- **Canonical references:** `specifications/ux-ui/design-system.md`, `design-tokens.json`, `component-library.md`, `interaction-patterns.md`, `form-standards.md`, `error-handling.md`, `accessibility.md`, `responsive-design.md`, `navigation.md`.
- **Screens/routes:** global `AppShell` around every route in `specifications/ux-ui/navigation.md` section 2; home `/`, login `/login`, not-found `*`.
- **Navigation and layout:** header with logo, primary navigation, theme switch and account menu; mobile menu button and focus-trapped drawer; footer with the simulated-payment notice; skip link first in DOM. Desktop max width 1280 px; mobile 16 px gutters.
- **Components and tokens:** `AppShell`, `Header`, `Footer`, `SkipLink`, `Button`, `Link`, `Input`, `PasswordInput`, `FormField`, `Alert`, `Toast`, `Skeleton`, `EmptyState`, `Dialog`, `Drawer`, `ThemeSwitch`, `NotFoundPage`, `NoAccessPage`. Colours, type, spacing, radius, focus and breakpoints come only from `design-tokens.json`; control boundaries use `border-control`.
- **Forms and validation:** FEAT-002 owns the static shell and shared form primitives only; login validation, error handling and session refresh behavior belong to FEAT-003 AC-036/AC-037.
- **State matrix:** initial/loading skeleton; empty home with "No listings yet" and a sell action; populated home; success toast for sign-out; field/global failure per `error-handling.md`; 401 redirect with `returnTo`; 403 no-access page; 404 not-found page; offline/dependency banner with retry; destructive dialogs with initial focus on Cancel; unsaved-changes dialog for dirty forms; sticky action bars never cover a focused input, composer or footer.
- **Accessibility and responsive:** WCAG 2.2 AA per `accessibility.md`; one `<h1>` per page; route-change focus to heading; visible focus ring; 44 px controls; reflow at 320 px; light/dark contrast; `prefers-reduced-motion`.
- **Browser scenarios and evidence:** (1) anonymous home at 1280x800 and 360x800; (2) authenticated header with USER/MODERATOR/ADMIN variants; (3) unknown route; (4) forced render error; (5) mocked 503 banner; (6) theme switch in both directions; (7) token-contrast check; (8) unmapped error code fixture. Capture desktop and mobile screenshots in the attempt folder and inspect them.
- **AC links:** AC-011, AC-012, AC-013, AC-015, AC-016, AC-017, AC-166, AC-167, AC-202.

## 12. Independent review gates

- Code Reviewer and QA Reviewer pass on the same candidate SHA.
- UX/UI Expert passes actual browser and screenshot inspection for AC-011, AC-012, AC-013, AC-015, AC-016, AC-017, AC-166, AC-167 and AC-202, covering desktop and mobile, keyboard, focus, light/dark and console.
- Any candidate change invalidates all previous reviews; critical/blocker/major findings require repair.
