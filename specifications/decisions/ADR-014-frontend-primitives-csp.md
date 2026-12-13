# ADR-014 — Frontend headless primitives, icons, fonts and CSP-safe theme bootstrapping

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Date: 2026-12-13 · Deciders: Solution Architect, Tech Lead, UX/UI & Frontend Expert
- Requirements: SRC-1 "React TS for frontend"; SRC-2 light/dark mode and modern UI; NFR-004, NFR-009,
  NFR-018; RULE-101; ADR-008

## Context

FEAT-002 needs accessible dialog, drawer, menu, tabs, combobox and tooltip behaviour. The architecture
requires CSP without `unsafe-inline`, no external CDN for fonts or icons, and no flash of the wrong theme.
The feasibility review marked these as blocking prerequisites for FEAT-002.

## Decision

1. **Headless primitives:** use one approved headless library, Radix UI primitives, pinned in
   `frontend/package.json`. No visual component library is added. Components in
   `specifications/ux-ui/component-library.md` own styling and composition.
2. **Icons:** use Lucide React outline icons, 20/24 px, 1.5 px stroke, bundled locally. No icon font and no
   external CDN.
3. **Font:** self-host Inter through `@fontsource/inter`; fall back to `system-ui, -apple-system, "Segoe UI",
   sans-serif`.
4. **Theme bootstrapping:** load an external `frontend/public/theme-init.js` synchronously before the app
   bundle. It reads the non-sensitive `theme` preference from `localStorage`, falls back to
   `prefers-color-scheme`, and sets `data-theme` on `<html>`. No inline script is permitted.
5. **CSP:** `script-src 'self'`; no `unsafe-inline` for scripts. Styles are bundled locally; if a style
   attribute is unavoidable it must be reviewed against the CSP.
6. **Browser evidence:** Playwright with axe is the browser test harness. It is a local/CI prerequisite;
   the Cloud sandbox does not provide it.

## Consequences

- New npm dependencies are subject to the NFR-014 dependency audit and must have no high/critical advisory.
- The UI has accessible primitives without a visual library or CDN dependency.
- Theme application is deterministic before first paint and compatible with the CSP.
- FEAT-002 must include the dependencies, theme-init script, CSP configuration and Playwright harness.

## Alternatives considered

- Build all primitives internally: rejected for the POC because it duplicates complex focus management.
- Inline theme script with a CSP hash/nonce: rejected because an external file is simpler and auditable.
- External Google Fonts or icon CDN: rejected because it violates local hosting and privacy constraints.
