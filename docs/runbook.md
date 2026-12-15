# Marketplace runbook

## First administrator

No public endpoint grants `ADMIN`. Bootstrap the first administrator from the environment:

1. Register the intended account through the normal registration flow. New accounts receive `USER` and `SELLER`.
2. Set `MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL` to that account's email on the backend service.
3. Restart the backend. `AdminBootstrap` grants `ADMIN` once and writes a `ROLE_GRANTED` audit row with `bootstrap` in the metadata.
4. Sign in again or wait for the 60-second role cache to expire. Further `MODERATOR` and `ADMIN` changes go through `/api/v1/admin/users`.

`MARKETPLACE_BOOTSTRAP_ADMIN_EMAIL` is optional. If the email has no registered account, startup logs a warning and grants nothing.
