# ADR-007 — Simulated payment with an internal double-entry ledger

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "mimics the monetary transactions (i.e. no payment API integration)";
  RULE-801…RULE-809; Q-003

## Context
The brief requires monetary behaviour without a payment provider. The system still needs an auditable
record of what would have moved, and idempotent capture so client retries cannot double-charge.

## Decision
- `POST /api/v1/orders/{orderId}/payment` performs a deterministic internal capture: one `payment` row
  (`provider=SIMULATED`, `status=CAPTURED`), order `AWAITING_PAYMENT → PAID`, listing `SOLD`, and ledger
  entries (buyer debit, seller credit, platform credit of the fee, fee = 0) in one transaction.
- `Idempotency-Key` is mandatory; a replay returns the original response.
- The UI labels all amounts as simulated; no card fields, no PSP SDK, no outbound payment call.
- Ledger is append-only and must balance to zero per order (enforced by a test and a reconciliation query).

## Alternatives considered
- Fake PSP with configurable failures: rejected for baseline 1 — adds states without a business need; can
  be added behind the same port later.
- Simulated wallet balances with top-ups: rejected — extra money-creation semantics and reconciliation
  burden; no source requirement.
- No ledger, only order status: rejected — loses auditability of money movement.

## Consequences
- Refunds and payouts are out of scope (EXC-01); a paid order cannot be cancelled by the seller.
- `PaymentGateway` is an interface with one `SimulatedGateway` implementation, so a real provider can be
  added without changing the order aggregate.
- Legal/tax reporting is out of scope; the ledger is illustrative and must be labelled as simulated.
