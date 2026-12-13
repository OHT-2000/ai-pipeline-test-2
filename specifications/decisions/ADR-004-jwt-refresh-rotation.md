# ADR-004 — Short-lived JWT access token + rotating opaque refresh cookie

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-2 "user registration, login and log out using secure session cookies and modern
  security standards"; SRC-1 "login, logout, authentication and authorization"; RULE-303…RULE-309; Q-007;
  A-17

## Context
The SPA needs stateless authorization for scale, but logout, suspension and theft recovery require
server-side revocation. The brief excludes third-party identity providers.

## Decision
- Access token: JWT HS256, 15 min, claims `sub`, `jti`, `iat`, `exp`, `roles`, `ver`; sent as
  `Authorization: Bearer`.
- Refresh token: 32 random bytes, stored only as SHA-256 hash, 14 days, rotated on every refresh; reuse
  revokes the whole family.
- Cookie: `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth`. This refresh cookie is the **secure session
  cookie** required by SRC-2; the short-lived access token stays in memory and is never persisted in
  `localStorage` or a readable cookie.
- Roles resolved per request from the database with a 60 s cache, so the JWT carries roles only for
  display and logging. Registration grants `SELLER`; only `SELLER` may create or publish listings.
- Password change, suspension and erasure revoke all refresh tokens.

## Alternatives considered
- Server-side sessions only: simplest revocation, but adds a datastore read per request and complicates
  horizontal scaling; refresh rotation gives most of the benefit.
- Long-lived JWT: rejected — no revocation, unacceptable for account suspension.
- OAuth2/OIDC provider: rejected — not requested, extra operational component.
- Refresh token in `localStorage`: rejected — XSS exposure.

## Consequences
- Access tokens remain valid up to 15 min after logout; acceptable and documented (RULE-306).
- CSRF risk on the refresh endpoint is mitigated by `SameSite=Lax`, an `Origin` check and a `POST`-only
  contract.
- Clients must implement refresh-on-401 with single-flight semantics (frontend shell requirement).
