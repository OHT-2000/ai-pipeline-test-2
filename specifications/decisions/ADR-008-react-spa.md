# ADR-008 — React 18 + TypeScript SPA served as static assets

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "React TS for frontend"; NFR-009, NFR-010

## Context
The brief mandates React with TypeScript. The UI has five distinct surfaces: public catalog, buyer flows,
seller workspace, moderator queue and admin console.

## Decision
- Vite-built SPA, React 18, TypeScript strict mode, React Router 6, TanStack Query 5, React Hook Form +
  Zod for forms, Tailwind CSS for styling.
- Route-level code splitting; role-gated routes; anonymous routes are public.
- One typed API client written against `contracts/api-v1.md` (no codegen in baseline 1) that maps
  `problem+json` into `ApiError { code, status, message, violations }`.
- Accessibility: semantic landmarks, labelled controls, focus management in dialogs, axe checks in tests.
- Served by Nginx; `/api` reverse-proxied to the backend so cookies are same-origin.

## Alternatives considered
- Next.js/SSR: rejected — no SEO requirement stated, adds a Node runtime to production.
- Redux: rejected — TanStack Query covers server state; local UI state is small.
- Material UI: rejected — heavy theming for a small design surface; Tailwind gives control and speed.

## Consequences
- Deep links must be rewritten to `index.html` by the proxy.
- Error-code driven UI messages require the catalogue to stay in sync; a test compares the frontend error
  map against `contracts/error-codes.md`.
- No SSR means social previews of listings are limited; acceptable for baseline 1.
