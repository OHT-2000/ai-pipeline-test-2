# Accessibility standard

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Target: **WCAG 2.2 Level AA** for all public and authenticated pages.
- Owner: UX/UI & Frontend Expert; implementation owned by each UI feature and reviewed by the UX/UI Expert.

## 1. Semantics and structure

- One `<h1>` per page; heading levels are sequential and never skip a level.
- Landmarks: `<header>`, `<nav aria-label="Primary">`, `<main id="main">`, `<footer>`. The skip link is
  the first focusable element and targets `#main`.
- Lists use list semantics; data tables use `<table>`, `<caption>`, `<th scope>`; layout tables are
  forbidden.
- Buttons perform actions; links navigate. Never use a clickable `<div>`.
- The document language is `en`; locale-dependent dates and numbers use `Intl`.
- Page title is unique and states the page and site: "Catalog — Marketplace".

## 2. Keyboard and focus

- Every interactive element is reachable and operable by keyboard in a logical order.
- Visible `:focus-visible` ring using the `focus` token, at least 2 px with 2 px offset, contrast ≥ 3:1.
- No keyboard traps. Dialogs and drawers trap focus intentionally, close on `Escape`, and restore focus.
- Route changes move focus to the page `<h1>` or main landmark and announce the page name.
- Custom controls (menus, comboboxes, tabs, file upload) implement the expected arrow/Home/End/Enter/Space
  behaviour.
- Skip link, header, filters, gallery thumbnails, bid panel, pagination, dialogs and tables are included in
  the keyboard test scenario for each UI feature.

## 3. Forms and errors

- Every input has a visible label; placeholder is not a label.
- Required state is conveyed in text and with `aria-required`; errors are associated via
  `aria-describedby` and `aria-invalid`.
- On submit failure, focus moves to the `ErrorSummary`; each error links to its field.
- Error messages are text, not colour-only. Success and error announcements use `aria-live` appropriately:
  `assertive` for submit-blocking errors, `polite` for background success.
- Preserve input after failure; do not move focus unexpectedly during typing.
- Provide help text for password, money, auction dates and contact-sharing consequences.

## 4. Colour and contrast

- Body text ≥ 4.5:1 against its background; large text (≥ 24 px or ≥ 19 px bold) ≥ 3:1.
- UI component boundaries, icons and focus indicators ≥ 3:1. Input, select, checkbox and control
  boundaries use `border-control`; the subtle `border` token is decorative only.
- State is never conveyed by colour alone: status badges include text, error fields include an icon and
  message.
- Both light and dark themes are checked; images and banners are not inverted.
- Do not use pure red/green pairs as the only distinction.

## 5. Images, media and icons

- Informative images have concise alt text; decorative images use `alt=""`.
- Listing images describe the product, not the file name. Banner alt text describes the campaign and is
  required by RULE-1104.
- Images are served from `/media/{id}/content`; the UI never derives alt text from `storagePath`.
- Icon-only buttons have an accessible name (`aria-label`) and a tooltip on hover/focus.
- Rating stars are not the only carrier of meaning: the average and count are text. An interactive rating
  is a radio group with a visible label per score.
- No autoplaying audio or video; no flashing content.

## 6. Motion and timing

- Respect `prefers-reduced-motion`; disable non-essential transitions and countdown animation.
- No content flashes more than three times per second.
- Auction countdowns provide a static end time; live per-second updates are not announced. Announce at
  60 seconds and at close.
- Users can pause or stop moving content; no auto-advancing carousels in baseline-4.
- Session and payment-window timeouts are explained before they expire where the API allows; the user can
  re-authenticate without losing unsaved form input where safe.

## 7. Zoom, reflow and touch

- Content reflows at 320 CSS px width without horizontal scrolling (except data tables that provide an
  accessible card alternative).
- Text scales to 200 % without loss of content or function; no fixed-height text containers.
- Touch targets are at least 24×24 CSS px (WCAG 2.2) and 44×44 px where practical.
- Spacing between targets prevents accidental activation.
- Orientation is not locked; the layout works in portrait and landscape.

## 8. Dialogs, menus and dynamic content

- Dialogs have `role="dialog"`, `aria-modal="true"`, a labelled title and a description where needed.
- Focus is trapped inside, initial focus is on the least destructive control, and focus returns to the
  trigger on close.
- Menus use `aria-expanded`, `aria-controls` and roving focus; `Escape` closes and restores focus.
- Loading and result updates use a single polite live region; do not announce every skeleton or poll.
- Live auction updates are throttled into one polite live region (for example "Current bid 21,00 €,
  5 bids") and never announce the heartbeat. A dropped stream announces "Live updates paused,
  reconnecting" once.
- New comments move focus to the new item and announce "Comment posted". Deletion announces
  "Comment deleted" and returns focus to the comment list heading.
- Validation errors and payment results are announced once, not repeatedly.

## 9. Testing and evidence

- Automated: axe-core in Vitest/React Testing Library for every page component; no serious or critical
  violations. Automated checks are necessary but not sufficient.
- Rating and comment tests cover keyboard operation, live-region announcements and focus after
  post/delete; SSE tests cover the reconnect announcement.
- Manual: keyboard-only pass, 200 % zoom, 320 px reflow, light/dark contrast spot checks, screen-reader
  smoke test (NVDA or VoiceOver where available).
- Visual review: the UX/UI Expert captures desktop (1280×800) and mobile (360×800) screenshots for each
  UI feature and inspects the actual images.
- Each UI feature lists its accessibility UX acceptance criterion in section 11 of its feature file.
- A known exception must be recorded with impact, workaround and owner; it cannot be silently ignored.

## 10. Control-boundary contrast

The baseline-1 `border` token does not meet 3:1 non-text contrast for controls (1.40:1 light, 1.49:1 dark).
This revision adds `border-control` at 3.78:1 light and 3.52:1 dark. Inputs, selects, checkboxes and other
control boundaries must use `border-control`; decorative dividers may continue to use `border`.
