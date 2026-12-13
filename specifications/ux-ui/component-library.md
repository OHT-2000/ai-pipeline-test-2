# Component library

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction A (`Refined Marketplace`) approved 2026-12-13; baseline-4 is a candidate pending Product Owner approval.
- Owner: UX/UI & Frontend Expert; implementation owned by FEAT-002 (frontend foundation).
- Components are React + TypeScript function components. Styling uses Tailwind classes backed by
  `design-tokens.json`. Primitive behaviour (dialog focus trap, menu, combobox) uses the approved headless library,
  Radix UI primitives, per ADR-014; no visual component library is assumed.

## 1. Inventory

| Component | Purpose | Variants | Required states | Used by |
|---|---|---|---|---|
| `AppShell` | Header, main, footer, skip link, route outlet | public, app | default, mobile drawer open | FEAT-002 |
| `Header` | Brand, navigation, account menu, theme switch | anonymous, user, moderator, admin | sticky, scrolled | FEAT-002 |
| `Footer` | Secondary links and simulated-payment notice | — | — | FEAT-002 |
| `SkipLink` | First focusable element | — | focus-visible | FEAT-002 |
| `Button` | Primary/secondary/destructive actions | primary, secondary, ghost, danger, link | default, hover, focus, active, disabled, loading | all |
| `IconButton` | Compact icon action | neutral, danger | default, hover, focus, disabled | all |
| `Link` | Inline and navigation links | inline, standalone | default, hover, focus, visited | all |
| `FormField` | Label, help, required marker, error association | text, select, textarea, checkbox group | default, focus, error, disabled, read-only | FEAT-002/003/005/011 |
| `Input` | Text, email, search, number | sm, md | default, focus, error, disabled | all forms |
| `PasswordInput` | Password field with show/hide control | — | default, focus, error, disabled, revealed | FEAT-003 |
| `Textarea` | Description and message body | — | default, focus, error, counter | FEAT-005/009 |
| `Select` | Category, sort, reason code | — | default, focus, error, disabled | FEAT-005/006/010 |
| `SearchFilters` | Catalog filter rail/drawer; URL is the source of truth | desktop rail, mobile drawer | idle, applied, invalid, error | FEAT-006 |
| `Checkbox` | Consent, filters | — | unchecked, checked, indeterminate, error | FEAT-003/013 |
| `RadioGroup` | Sale mode, condition | inline, stacked | default, selected, error | FEAT-005 |
| `MoneyInput` | Amount in minor units with EUR suffix | — | default, focus, error, disabled | FEAT-005/007 |
| `DateTimeInput` | Auction end date/time (UTC display, local input) | — | default, focus, error | FEAT-005 |
| `FileUploader` | Local multipart image selection, progress, retry, remove | single, multiple | idle, uploading, ready, error, removed | FEAT-005/011 |
| `UploadDropzone` | Drag-and-drop wrapper for local uploads with keyboard fallback | listing, banner | idle, dragover, uploading, error | FEAT-005/011 |
| `ErrorSummary` | Page-level error list with links to fields | — | visible, focused | all forms |
| `InlineError` | Field-level error text | — | visible | all forms |
| `Alert` | Persistent info/success/warning/danger message | info, success, warning, danger | default, dismissible | all |
| `Toast` | Transient confirmation for non-critical success | success, info | enter, exit, paused | all |
| `Badge` | Status and role pills | neutral, success, warning, danger, info | — | FEAT-004/005/007/008/010/011 |
| `StatusBadge` | Listing/order/auction status | per enum | — | FEAT-005/007/008/010 |
| `RoleBadge` | USER, SELLER, MODERATOR, ADMIN | role-specific | — | FEAT-004 |
| `Card` | Generic surface | flat, raised | — | all |
| `ListingCard` | Catalog result card | grid, list | default, hover, focus, sold/expired | FEAT-006 |
| `ImageGallery` | Listing images with thumbnails; full-size view opens in a dialog only on click | detail, compact | loading, single, multiple, full-size, error | FEAT-006 |
| `PriceDisplay` | Formatted EUR amount and optional label | fixed, bid, total | — | FEAT-005/006/007/008 |
| `Countdown` | Auction time remaining | inline, prominent | running, ending-soon, ended | FEAT-006/007 |
| `BidPanel` | Current bid, minimum next bid, bid form, buy-now, live connection state | desktop sticky, mobile bottom bar | anonymous, eligible, seller, closed, live, reconnecting, error | FEAT-007 |
| `BidHistory` | Accepted bids for an auction | compact, full | loading, empty, populated, error | FEAT-007 |
| `RatingStars` | Read-only average/count and interactive 1–5 star input | compact, detail, input | empty, partial, interactive, disabled, error | FEAT-006/008 |
| `RatingForm` | Rate a completed order once | inline, dialog | idle, submitting, success, duplicate, error | FEAT-008 |
| `CommentList` | Paginated public comments | detail, compact | loading, empty, populated, error | FEAT-006/014 |
| `CommentComposer` | Authenticated comment form with counter | inline | idle, submitting, error, rate-limited | FEAT-014 |
| `CommentItem` | Author, timestamp, body, delete action | author, moderator, deleted | visible, can-delete, deleting, error | FEAT-014 |
| `MessageBubble` | Inquiry message with sender and timestamp | own, other, system | sent, read, error | FEAT-009 |
| `DataTable` | Dense admin/moderation tables | default, compact | loading, empty, error, sorted | FEAT-004/010/012 |
| `MetricCard` | Admin metric summary with value and trend | value, trend | loading, empty, populated, error | FEAT-012 |
| `Sparkline` | Simple trend visual with text/table alternative | line, bar | populated, empty | FEAT-012 |
| `Pagination` | Page navigation | numbered, compact | first, middle, last, disabled | FEAT-004/006/010/012 |
| `Dialog` | Modal surface | sm, md, lg | open, closing, focus-trapped | FEAT-004/010/011/013 |
| `ConfirmDialog` | Destructive confirmation | danger, neutral | default, busy | FEAT-005/010/013 |
| `Drawer` | Mobile navigation and filters | left, bottom | open, closing | FEAT-002/006 |
| `Tabs` | Buyer/seller orders, admin sections | underline, pill | selected, focus | FEAT-008/012 |
| `Breadcrumbs` | Location in hierarchy | — | — | FEAT-005/006/010 |
| `Skeleton` | Loading placeholder | text, card, table | animated, reduced-motion | all |
| `EmptyState` | No data / no results | neutral, action | — | all |
| `BannerSlot` | Marketing banner region | hero, side, detail | loading, empty, populated, error | FEAT-011 |
| `NoAccessPage` | 403 explanation | — | — | FEAT-002 |
| `NotFoundPage` | 404 explanation | — | — | FEAT-002 |
| `ThemeSwitch` | Light/dark toggle | — | light, dark | FEAT-002 |

## 2. Component rules

- Every interactive component has a visible `:focus-visible` ring using the `focus` token, a minimum
  44×44 px target where practical (24×24 px absolute minimum), and a disabled state that is not conveyed
  by colour alone.
- Input, select, checkbox and control boundaries use `border-control` (>=3:1 contrast), not the decorative
  `border` token.
- Status and role badges use icon + text + colour; raw enum values are never shown.
- Buttons that trigger a request show a busy state, keep their label, set `aria-busy`, and cannot be
  submitted twice.
- `Alert` is used for persistent page-level messages; `Toast` only for transient confirmations. Errors are
  never toast-only.
- `DataTable` collapses to a definition-list card layout below 768 px; no horizontal scrolling for core
  content.
- `Dialog` and `Drawer` trap focus, close on `Escape`, restore focus to the trigger, and have a labelled
  title. Destructive dialogs name the object and the consequence.
- `ListingCard` exposes the title as the link; the whole card is not a click target, so text selection and
  keyboard navigation stay predictable.
- `BidPanel` disables the bid control for anonymous, seller and closed states, with an explanatory message
  and a login or back-to-listing action. When the SSE stream is connected it shows a subtle "Live" label;
  when it drops it shows "Reconnecting" and falls back to polling without changing layout.
- `RatingStars` exposes a text equivalent ("4.6 out of 5, 18 ratings") to assistive technology; the input
  variant is a radio group with visible labels and keyboard arrow support. It never uses colour alone.
- `CommentComposer` counts characters, disables submit while empty, and keeps the draft on a recoverable
  error. `CommentItem` only shows the delete action when the viewer may use it; moderator deletion opens a
  reason dialog and explains that the comment is hidden, not erased.
- `UploadDropzone` is optional sugar over `FileUploader`; the file input remains keyboard reachable and the
  drop area is not the only way to choose a file.
- `ListingCard` shows the rating average/count and comment count without pushing the title or price out of
  the card at narrow widths.
- `Countdown` uses `aria-live="off"` for per-second updates to avoid screen-reader noise; a static
  "Ends at" time is always present, and an `aria-live="polite"` announcement fires at 60 seconds and at
  close.
- `PriceDisplay` always renders `1 234,56 €` with a non-breaking space and the word "simulated" where the
  payment context requires it.

## 3. Composition and ownership

- FEAT-002 delivers the shell, tokens, Button, Link, Input, PasswordInput, FormField, Alert, Toast,
  Skeleton, EmptyState, Dialog, Drawer, ThemeSwitch, NotFoundPage and NoAccessPage.
- Later features add domain components (`ListingCard`, `SearchFilters`, `BidPanel`, `BidHistory`,
  `MessageBubble`, `MetricCard`, `Sparkline`, `DataTable` columns, `BannerSlot`) and must reuse the
  foundation rather than fork it.
- A new shared component is extracted on the second use, not the first.
- Component changes that affect another feature require coordination with that feature owner and a
  regression check.
