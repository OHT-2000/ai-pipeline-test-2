# ADR-005 — Local filesystem media storage with relative paths in the database

- Status: accepted by Product Owner Q-018, 2026-12-13; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13 · Date: 2026-12-13
- Requirements: SRC-2 "Images stored on the drive with the path in the database"; SRC-1 "picture upload";
  RULE-510…RULE-512; NFR-017

## Context
SRC-2 explicitly requires images to be stored on the application's drive with the path recorded in the
database. The earlier `baseline-1` design used an S3-compatible store with pre-signed uploads; that
conflicts with the current source and adds an external service to a local POC. Uploads must still be
validated and must not exhaust application memory or allow path traversal.

## Decision
- Store validated image bytes under a configurable root (`MEDIA_ROOT`, default `/data/media`) in
  server-generated subdirectories (`listing/<uuid>/...`, `banner/<uuid>/...`).
- Record only the **relative** path in `media_upload.storage_path` (and the banner's media reference);
  never store an absolute path or a user-supplied filename.
- Accept a `multipart/form-data` upload at `POST /api/v1/media/uploads`; stream to a temporary file,
  verify size, magic bytes and pixel dimensions, then move atomically into the media root and mark the
  row `READY`.
- Serve images through `GET /api/v1/media/{mediaId}/content` (or a Nginx alias with no directory
  listing), with cache headers; unattached uploads are visible only to their owner.
- A daily job removes detached/expired files within 24 h; deleting a listing deletes its files.
- In Docker, mount a named `media-data` volume at `/data/media`; back up the volume with PostgreSQL.

## Alternatives considered
- S3-compatible object storage (previous baseline): rejected — conflicts with SRC-2 and adds MinIO to the
  POC.
- Store bytes in PostgreSQL (`bytea`): rejected — bloats backups, poor streaming.
- Client writes directly to a shared path: rejected — no server-side validation or authorization.
- Keep pre-signed URLs with a local S3 gateway: rejected — unnecessary complexity for the POC.

## Consequences
- The application is stateful with respect to the media volume; horizontal scaling requires a shared
  volume or a future storage-port adapter.
- Path handling must normalize and reject traversal; tests cover `../`, absolute paths and symlinks.
- Backup and restore include both PostgreSQL and the media volume.
