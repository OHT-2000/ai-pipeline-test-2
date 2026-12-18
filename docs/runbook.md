# Marketplace runbook

## First administrator

No public endpoint grants `ADMIN`. Bootstrap the first administrator from the environment:

1. Register the intended account through the normal registration flow. New accounts receive `USER` and `SELLER`.
2. Set `MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL` to that account's email on the backend service.
3. Restart the backend. `AdminBootstrap` grants `ADMIN` once and writes a `ROLE_GRANTED` audit row with `bootstrap` in the metadata.
4. Sign in again or wait for the 60-second role cache to expire. Further `MODERATOR` and `ADMIN` changes go through `/api/v1/admin/users`.

`MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL` is optional. If the email has no registered account, startup logs a warning and grants nothing.

## Demo data (local PoC)

`docker compose up --build` loads deterministic demo data through the repeatable Flyway
migration `backend/src/main/resources/db/demo/R__demo_seed.sql`. The backend
uses `SPRING_FLYWAY_LOCATIONS=classpath:db/migration,classpath:db/demo` in
`infra/docker-compose.yml`; tests keep the default migration location and never
load this data.

All demo accounts use the password `DemoPass!2026`:

| Role | Email | Useful for |
| --- | --- | --- |
| Admin | `admin@demo.marketplace` | Admin overview, users, categories, banners, metrics, audit, privacy |
| Moderator | `moderator@demo.marketplace` | Report queue, moderation actions |
| Seller | `mara.seller@demo.marketplace` | Active listings, open auction, seller orders and inquiries |
| Seller | `jonas.seller@demo.marketplace` | Scheduled auction, sold auction, suspended listing |
| Buyer | `lea.buyer@demo.marketplace` | Completed orders, ratings, inquiries, privacy history |
| Buyer | `timo.buyer@demo.marketplace` | Paid and awaiting-payment orders |

The data covers fixed-price and auction listings, bids, completed and pending
orders, payments and ledger entries, ratings, comments, inquiry threads,
moderation reports/actions, privacy request history, and seven days of admin
metrics.

To start with an empty marketplace instead:

```bash
SPRING_FLYWAY_LOCATIONS=classpath:db/migration docker compose up --build
```
