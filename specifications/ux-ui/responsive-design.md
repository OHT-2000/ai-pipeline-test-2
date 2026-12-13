# Responsive design

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert. Default web profile: desktop and mobile.
- Review viewports: **desktop 1280×800** and **mobile 360×800**. Additional checks at 768 px and 1024 px
  during implementation.

## 1. Breakpoints and grid

| Name | Width | Grid | Gutters | Navigation |
|---|---|---|---|---|
| Mobile | 360–767 px | 4 columns | 16 px | Menu button + drawer; bottom action bar for bid/pay |
| Tablet | 768–1023 px | 8 columns | 24 px | Collapsible header; two-column forms where useful |
| Desktop | 1024–1279 px | 12 columns | 24 px | Full header; sticky bid panel |
| Wide | ≥1280 px | 12 columns, max 1280 px | 24 px | Centered container; no stretched content |

No horizontal scrolling at 320 CSS px except an explicitly scrollable data table that also offers a card
view. Content order follows the DOM; visual order never contradicts focus order.

## 2. Page layouts

### Home
- Mobile: hero banner (16:9), category chips, one-column listing grid, footer stacked.
- Desktop: hero banner, category row, 4-column listing grid (3 at tablet), sidebar banner slot.

### Catalog
- Mobile: search field, "Filters" button opening a bottom drawer, one-column cards, pagination as
  previous/next plus page count.
- Tablet: two-column cards, filters in a collapsible panel.
- Desktop: left filter rail (240 px), 3-column results, pagination at the bottom.
- The filter state lives in the URL so it survives refresh and sharing.

### Listing detail
- Mobile: gallery (swipeable, thumbnails), title, rating summary, price, auction panel as a sticky bottom
  bar, seller summary, description, comments, bid history, report action. The bottom bar does not cover the
  footer or the comment composer.
- Desktop: two columns (gallery 7/12, summary and bid panel 5/12); bid panel sticky within the summary
  column; description, comments and bid history below.
- Comments use a single column at all widths; the composer stays above the list on mobile so the keyboard
  does not hide it.
- Images use `srcset`/`sizes`; the hero is 16:9 and never causes layout shift. Thumbnails switch the
  inline main image; the full-size image opens in a dialog only when the main image or a thumbnail is
  activated, and Escape closes it.

### Auth pages
- Mobile: single column, full-width controls, logo above the form, no marketing sidebar.
- Desktop: centered 420 px card on a neutral background; no split-screen imagery that hides the form.

### Seller workspace and editors
- Mobile: list of listings as cards, editor as a single column, image uploader full width, sticky save bar.
- Desktop: table/list hybrid with status filters, two-column editor (fields + live preview), image grid.

### Orders and inquiries
- Mobile: order cards; order detail stacked with the rating form after the receipt confirmation; inquiry
  thread with a fixed composer above the keyboard-safe area; message list scrolls independently.
- Desktop: order table; two-column order detail (summary + payment/contact/rating); inquiry list (320 px)
  beside the thread.

### Moderation and admin
- Mobile: tables collapse to cards; actions in an overflow menu with a labelled button; filters in a
  drawer.
- Desktop: dense tables with sticky headers, filter bar, side panel for detail; metrics as a responsive
  grid of small charts/tables.
- Admin pages are usable at 768 px but optimized for 1280 px.

### Privacy
- Mobile: stacked sections; destructive erasure action separated by a divider and confirmation dialog.
- Desktop: two-column overview (consent history, requests) with the erasure action in a danger zone.

## 3. Components across widths

| Component | Mobile | Desktop |
|---|---|---|
| Header | Menu button, logo, account icon | Full navigation and account menu |
| DataTable | Card list with labels | Table with sticky header |
| Filters | Bottom drawer | Left rail / inline bar |
| Bid panel | Sticky bottom bar | Sticky right column |
| Rating stars | Inline text + stars, wraps under title | Inline beside title |
| Comments | Single column, composer above list | Single column below description |
| Dialog | Full-screen sheet | Centered modal, max 560 px |
| Pagination | Previous/next + count | Numbered pages |
| Image gallery | Swipe + dots; tap opens full-size dialog | Thumbnail rail + main image; click opens full-size dialog |
| Toast | Bottom, above safe area | Bottom-right |

## 4. Typography and spacing

- Body text stays 16 px on mobile; do not shrink to fit.
- Headings scale down one step on mobile (e.g. 32 px → 24 px) but never below 20 px for page titles.
- Vertical rhythm uses the 4/8/12/16/24/32/48/64 scale; sections use 32–48 px separation.
- Line length is capped at 72 characters on desktop; description text is capped at 68.

## 5. Touch, keyboard and orientation

- Primary actions are at least 44×44 px on touch; secondary controls at least 24×24 px.
- Sticky bottom bars account for `env(safe-area-inset-bottom)` and never obscure the focused input.
- The mobile drawer and dialogs trap focus and restore it; `Escape` closes them where a keyboard exists.
- Portrait and landscape both work; no orientation lock.
- Hover-only affordances have a focus and touch equivalent.

## 6. Performance expectations

- Images are lazy-loaded below the fold and have explicit width/height to prevent layout shift.
- The catalog first page targets a fast first contentful paint on a 4G profile; this is a design target,
  not a measured result (NFR-002 is non-gated for the POC).
- No layout-dependent JavaScript beyond the shell; skeletons match final dimensions.

## 7. Responsive acceptance evidence

- Every UI feature's UX acceptance criteria require desktop and mobile screenshots in the attempt folder,
  taken from the actual rendered app with safe synthetic data.
- The UX/UI Expert inspects the images and records viewport, scenario and observation; file presence alone
  is not evidence.
- A feature fails visual review if it has horizontal overflow, clipped text, unreachable controls, a
  sticky element covering content, or a layout that changes meaning between widths.

## 8. Sticky action-bar collisions

- A sticky bid/pay/save bar must not cover the footer, comment composer, focused input, validation summary
  or a dialog.
- The bar respects `env(safe-area-inset-bottom)` and moves with the visual viewport when the keyboard
  opens. If a collision cannot be avoided, hide the bar while the keyboard is open and restore it on close.
- The bar never overlays a drawer or dialog; it is hidden while either is open.
- At 320 px, the primary label may wrap but must not truncate the action verb or amount.
- Sticky bars are not used on auth, account, privacy or admin table pages.
