# Design system — Marketplace

- Baseline: `marketplace-v2-baseline-4` · Status: **CANDIDATE — pending Product Owner approval**
- Direction: **A — Refined Marketplace**, approved by the Product Owner on 2026-12-13; baseline-4 candidate is pending Product Owner approval.
- The previous `marketplace-v2-baseline-1` design system is historical; this revision is part of the
  candidate `marketplace-v2-baseline-4`.
- Implementation stack: React 18 + TypeScript strict + Vite + Tailwind. Tokens are consumed through
  `tailwind.config.ts` and CSS custom properties. No visual component library is assumed.

## 1. Principles

1. **Content first.** Listing images, titles, prices and auction state are the hierarchy; chrome is quiet.
2. **Trust through clarity.** Money, deadlines, permissions and destructive actions are explicit.
3. **One obvious next action.** Each screen has one primary action; secondary actions are quieter.
4. **Accessible by default.** WCAG 2.2 AA is a release condition, not a retrofit.
5. **Consistent, not uniform.** Consumer screens are comfortable; seller screens compact; moderation and
   admin dense.
6. **No dark patterns.** No fake urgency, no pre-checked consent, no hidden fees.

## 2. Typography

- Family: `Inter` self-hosted with `system-ui, -apple-system, "Segoe UI", sans-serif` fallback.
- Monospace only for correlation ids and technical metadata: `JetBrains Mono`, `ui-monospace`.
- Scale (rem): `0.75 / 0.875 / 1 / 1.125 / 1.25 / 1.5 / 1.875 / 2.25`.
- Line height: `1.25` display, `1.5` body, `1.6` long description.
- Weights: 400 body, 500 labels/buttons, 600 headings, 700 prices and countdowns.
- Body copy is 16 px on mobile and desktop; never smaller than 12 px.
- Numeric data uses `font-variant-numeric: tabular-nums` for prices, totals, bid amounts, counts and
  countdowns.
- Prose measure max 72 characters; listing descriptions max 68.

## 3. Colour and semantics

Semantic roles, not raw palette names, are used in components. Both themes share role names and swap
values. This revision keeps the approved palette and adds control-surface roles.

| Role | Light | Dark | Use |
|---|---|---|---|
| `background` | `#F7F7F5` | `#101416` | Page background |
| `surface` | `#FFFFFF` | `#181D20` | Cards, panels |
| `surface-raised` | `#FFFFFF` | `#1E2428` | Dialogs, popovers, sticky panels |
| `surface-muted` | `#F0F1EF` | `#22282C` | Secondary panels, table headers |
| `surface-sunken` | `#ECEEEA` | `#0B0F11` | Page bands, filter rails, empty regions |
| `text` | `#171A1C` | `#F3F5F4` | Primary text |
| `text-muted` | `#5B6368` | `#A8B2B7` | Secondary text, metadata |
| `border` | `#D7DBD9` | `#333B40` | Decorative dividers only |
| `border-control` | `#7A858A` | `#6B7280` | Input, select, checkbox and control boundaries |
| `primary` | `#0F766E` | `#2DD4BF` | Primary actions, links, selected state |
| `primary-hover` | `#115E59` | `#5EEAD4` | Hover/pressed primary |
| `on-primary` | `#FFFFFF` | `#06201D` | Text on primary |
| `success` | `#166534` | `#4ADE80` | Paid, active, completed |
| `warning` | `#92400E` | `#FBBF24` | Ending soon, pending, reserve not met |
| `danger` | `#B91C1C` | `#F87171` | Errors, destructive actions, suspended |
| `info` | `#1D4ED8` | `#93C5FD` | Neutral notices |
| `rating` | `#B45309` | `#FCD34D` | Filled rating stars |
| `rating-empty` | `#8A9499` | `#6B7280` | Empty star outline |
| `focus` | `#0F766E` | `#5EEAD4` | Focus ring |
| `overlay` | `rgba(23,26,28,.48)` | `rgba(0,0,0,.62)` | Dialog backdrop |

### Contrast checks

| Pair | Light ratio | Dark ratio | Requirement |
|---|---:|---:|---|
| `text` on `background` | 16.30:1 | 16.92:1 | >=4.5:1 |
| `text-muted` on `background` | 5.71:1 | 8.57:1 | >=4.5:1 |
| `primary` on `background` | 5.10:1 | 9.95:1 | >=4.5:1 |
| `on-primary` on `primary` | 5.47:1 | 9.16:1 | >=4.5:1 |
| `danger` on `background` | 6.03:1 | 6.70:1 | >=4.5:1 |
| `warning` on `background` | 6.61:1 | 11.10:1 | >=4.5:1 |
| `success` on `background` | 6.65:1 | 10.63:1 | >=4.5:1 |
| `focus` on `background` | 5.10:1 | 12.52:1 | >=3:1 |
| `border-control` on `surface` | 3.78:1 | 3.52:1 | >=3:1 |

The approved `border` token is intentionally a decorative divider (1.40:1 light, 1.49:1 dark). It must
not be used as the only boundary of an input or control; use `border-control` for that.

State is never conveyed by colour alone. Status badges use icon + text + colour.

## 4. Surfaces, elevation and borders

- `surface-sunken` separates page bands and filter rails from content cards.
- `surface` is the default card/panel.
- `surface-raised` is for dialogs, popovers and sticky panels; it may use the single raised shadow.
- Borders are preferred over shadows for dense tables and forms.
- Radius: 4 px controls, 8 px cards/panels, 12 px dialogs, 999 px pills.
- No shadow stacking; no glassmorphism; no decorative gradients.

## 5. Spacing, grid and radius

- Spacing scale: 4, 8, 12, 16, 24, 32, 48, 64 px.
- Container: max 1280 px; 24 px desktop gutters, 16 px mobile.
- Grid: 12 columns desktop (>=1024), 8 tablet (768–1023), 4 mobile (<768).
- Vertical rhythm: 8 px inside controls, 16–24 px card padding, 32–48 px between sections.
- Radii: 4 px controls, 8 px cards, 12 px dialogs, 999 px pills.

## 6. Focus and interaction states

- `:focus-visible` ring: 2 px solid `focus`, 2 px offset; visible on both themes and against images.
- Hover is never the only affordance; every hover action has focus and touch equivalents.
- Disabled controls use reduced opacity plus `aria-disabled` where appropriate; disabled is not conveyed
  by colour alone.
- Busy controls keep their label, set `aria-busy`, and cannot be submitted twice.
- Selected tabs, filters and theme switches expose `aria-selected`, `aria-pressed` or `aria-current`.

## 7. Iconography and imagery

- One outline icon set, 20/24 px, 1.5 px stroke, always paired with a label except icon-only buttons with
  an accessible name. The approved set is Lucide React per ADR-014; no icon font and no external CDN.
- Listing images: 4:3 cards, 16:9 detail hero, `object-fit: cover`, explicit width/height, neutral
  placeholder with alt text.
- Banner images: text is part of the image; required `altText` describes campaign and target.
- User uploads are raster only (JPEG/PNG/WebP); no SVG uploads.

## 8. Motion

- 120–200 ms for state changes, 240 ms for dialogs; easing `cubic-bezier(0.2,0,0,1)`.
- Respect `prefers-reduced-motion`; remove non-essential transitions and countdown animation.
- Countdowns update once per second without moving layout or focus.

## 9. Density

| Context | Density | Row height | Body size |
|---|---|---|---|
| Catalog and detail | Comfortable | 44 px controls | 16 px |
| Seller workspace and orders | Compact | 36 px rows | 14–16 px |
| Moderation and admin | Dense | 32–36 px rows | 14 px |
| Dialogs and forms | Comfortable | 44 px controls | 16 px |

## 10. Theming

- Light theme is default. Dark theme follows `prefers-color-scheme` until the user chooses.
- The choice is stored as a non-sensitive UI preference in `localStorage`.
- Theme bootstrapping must avoid a flash of the wrong theme. The approved mechanism is an external
  `frontend/public/theme-init.js` loaded before the app bundle; no inline script (ADR-014).
- Both themes pass the same contrast checks; images are not inverted.
- The theme switch is a labelled control with `aria-pressed`.

## 11. Governance

- A component may not hard-code a colour, spacing or radius that exists as a token.
- Token changes require updating both themes, `design-tokens.json`, affected component states and the
  contrast check.
- The frontend foundation should include a token-contrast unit test and an axe smoke test.
- New shared components are extracted on the second use, not the first.
- This revision is part of the candidate baseline-4. Implementation starts only when the Product
  Owner requests the next eligible feature.
