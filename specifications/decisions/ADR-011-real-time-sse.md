# ADR-011 — Server-Sent Events for real-time auction updates

- Status: accepted by Product Owner Q-019, 2026-12-13; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13 · Date: 2026-12-13
- Requirements: SRC-2 "Live bids should be handled in real time (events)"; RULE-713; NFR-016

## Context
Bidders should see new bids and the close state without manual refresh. The platform already has an
authoritative REST snapshot. Full duplex is not required: the server pushes auction state, the client
sends bids over REST.

## Decision
- Expose `GET /api/v1/catalog/listings/{id}/events` as an anonymous SSE stream for public auction state.
- Events: `bid` (current high, bid count, minimum next bid, masked bidder name, placedAt) and `closed`
  (auction status, listing status, final price). Event ids are monotonically increasing per listing.
- Publish after the bid/close transaction commits (`@TransactionalEventListener(AFTER_COMMIT)`); a failed
  publish is logged and never fails the business transaction.
- Heartbeat every 20 s; disconnect after the auction closes plus a short grace period; per-IP connection
  cap.
- The frontend uses `EventSource` when available and falls back to polling the detail endpoint every 15 s
  when the stream errors or the browser lacks support. Polling is also the recovery path after reconnect.

## Alternatives considered
- WebSocket/STOMP: rejected — bidirectional protocol and extra client library for a one-way stream.
- Long polling only: rejected — higher latency and more request churn; kept as fallback.
- Message broker: rejected — unnecessary infrastructure for a single-instance POC.

## Consequences
- The REST detail endpoint remains the source of truth; SSE is an optimization, not a consistency
  guarantee.
- SSE connections consume server resources; the POC uses a small per-IP cap and heartbeats.
- Tests cover event publication after commit, payload redaction, reconnect and polling fallback.
