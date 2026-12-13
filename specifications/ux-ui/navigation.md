# Navigation and route map

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert; route contract coordinated with the Solution Architect and Tech Lead.
- The SPA is served at `/` with deep-link fallback to `index.html` (FEAT-002). The server remains the
  authorization enforcement point; hiding a route is not a security control.

## 1. Global layout

| Region | Desktop | Mobile |
|---|---|---|
| Header | Logo, primary navigation, search shortcut, theme switch, account menu | Logo, menu button, account icon; drawer holds navigation |
| Main | Container max 1280 px, page-specific layout | Full width, 16 px gutters |
| Footer | About/help links, simulated-payment notice, privacy link, theme note | Stacked links |
| Announcement | Optional banner slot `HOME_HERO` on home only | Same, full width |

The header is sticky on catalog and detail pages, static on auth pages. The skip link is the first
focusable element on every page.

## 2. Route inventory

| Route | Page | Auth | Roles | Entry points | Exit paths | Feature |
|---|---|---|---|---|---|---|
| `/` | Home: hero banner, featured/latest listings, category shortcuts | anonymous | all | logo, footer | catalog, detail, login, register | FEAT-002, 006, 011 |
| `/catalog` | Catalog search/results | anonymous | all | home, header "Browse", category shortcut | detail, filters, pagination | FEAT-006 |
| `/catalog?query=&category=&saleMode=&minPriceMinor=&maxPriceMinor=&sort=&page=&size=` | Filtered catalog (URL is the source of truth) | anonymous | all | filters, shared links | detail, clear filters | FEAT-006 |
| `/listings/:id` | Listing detail, gallery, rating summary, auction panel with live updates, comments, seller summary | anonymous | all | catalog, direct link, order history | bid/buy/login, inquiry, comment, report | FEAT-006, 007, 008, 009, 010, 014 |
| `/login` | Login | anonymous | all | protected-route redirect, header | `returnTo`, register, reset | FEAT-003 |
| `/register` | Registration | anonymous | all | login, header | login, home | FEAT-003 |
| `/forgot-password` | Password reset request | anonymous | all | login | login | FEAT-003 |
| `/reset-password?token=` | Password reset confirm | anonymous | all | reset request | login | FEAT-003 |
| `/sell` | Seller workspace: own listings by status | user | SELLER+ | header "Sell", account menu | editor, detail, archive | FEAT-005 |
| `/sell/new` | Create draft | user | SELLER+ | seller workspace | editor, cancel | FEAT-005 |
| `/sell/:id/edit` | Edit draft/active listing | owner | SELLER+ | seller workspace | publish, archive, cancel | FEAT-005 |
| `/account` | Profile, contact-sharing consent, password, privacy entry | user | USER+ | account menu | save, privacy, logout | FEAT-003, 013 |
| `/orders` | Buyer and seller orders (tabs) | user | USER+ | account menu, order confirmation | order detail | FEAT-008 |
| `/orders/:id` | Order detail, simulated payment, receipt confirmation, rating form, counterparty contact after payment | participant | USER+ | orders, auction win, buy-now | pay, cancel, confirm, rate, inquiry | FEAT-008, 009 |
| `/inquiries` | Thread list by role | user | USER+ | account menu, listing detail | thread | FEAT-009 |
| `/inquiries/:id` | Thread with messages and close action | participant | USER+ | inquiries, listing detail | send, close, order | FEAT-009 |
| `/listings/:id/report` | Report a listing with a reason code | authenticated non-owner | USER+ | listing detail | submit, cancel | FEAT-010 |
| `/moderation` | Report queue and comment moderation entry points | moderator | MODERATOR, ADMIN | header moderation link | report detail, hide, suspend, delete comment | FEAT-010, 014 |
| `/moderation/reports/:id` | Report review and resolution | moderator | MODERATOR, ADMIN | queue | resolve, hide, suspend, delete comment | FEAT-010, 014 |
| `/moderation/actions` | Moderation audit history | moderator | MODERATOR, ADMIN | moderation | filter | FEAT-010 |
| `/admin` | Admin overview | admin | ADMIN | header admin link | users, categories, banners, metrics, audit, privacy | FEAT-004 |
| `/admin/users` | User list and role editor | admin | ADMIN | admin overview | grant/revoke | FEAT-004 |
| `/admin/categories` | Category table and editor | admin | ADMIN | admin overview | create/rename/reorder/deactivate | FEAT-004 |
| `/admin/banners` | Banner list | admin | ADMIN | admin overview | create/edit/delete | FEAT-011 |
| `/admin/banners/new`, `/admin/banners/:id/edit` | Banner editor | admin | ADMIN | banner list | save, cancel | FEAT-011 |
| `/admin/banners/:id/stats` | Banner daily statistics | admin | ADMIN | banner list | back | FEAT-011 |
| `/admin/metrics` | Business metrics dashboard | admin | ADMIN | admin overview | date range | FEAT-012 |
| `/admin/audit` | Audit log query | admin | ADMIN | admin overview | filter | FEAT-012 |
| `/admin/privacy` | Privacy request list | admin | ADMIN | admin overview | filter | FEAT-013 |
| `/privacy` | Privacy overview and consent history | user | USER+ | account, footer | export, erasure | FEAT-013 |
| `*` | Not found | anonymous | all | any bad link | home, catalog | FEAT-002 |

## 3. Header content by role

| Role | Visible actions |
|---|---|
| Anonymous | Browse, Log in, Register, theme switch |
| USER | Browse, Orders, Inquiries, Account menu, Log out, theme switch |
| SELLER | USER actions + Sell |
| MODERATOR | SELLER actions + Moderation |
| ADMIN | MODERATOR actions + Admin |

The account menu is a labelled disclosure. Role-conditional links are hidden from users without the role,
but the server still returns `403` if they call the endpoint directly.

## 4. Protected-route behaviour

- Anonymous access to a protected route redirects to `/login?returnTo=<same-origin-relative-path>`.
- `returnTo` must start with `/`, must not start with `//`, and must not contain a scheme or host;
  otherwise it is discarded and the user lands on `/`.
- After login, the user returns to `returnTo`; after registration, the same rule applies.
- A user without the required role sees a `NoAccessPage` with an explanation and a link home; no data is
  rendered. The server is still the enforcement point.
- A `401` that cannot be refreshed clears client auth state and redirects to login once. A `403` never
  redirects; it renders the no-access state.

## 5. Navigation state and focus

- The current route is exposed with `aria-current="page"`.
- On route change, focus moves to the `<h1>` (tabindex `-1`) or to the main landmark; a screen-reader
  announcement states the page name.
- The mobile drawer traps focus while open, closes on `Escape`, and returns focus to the menu button.
- Browser back/forward restores filters from the URL; no modal state is required to navigate.
- Deep links to hidden or deleted listings render the not-found page, not an empty shell.

## 6. Footer

- Links: Home, Catalog, Help/FAQ (static), Privacy, Terms, Accessibility statement.
- A persistent, plain-language notice: "Payments are simulated in this demonstration. No money moves."
- The footer never contains a login form or marketing consent control.
