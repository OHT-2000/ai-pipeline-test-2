# ADR-003 — Result pattern for business failures, RFC 7807 on the wire

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Requirements: SRC-1 "Result pattern for predictable errors, exceptions for exceptional error";
  RULE-101, RULE-104, NFR-006

## Context
Throwing exceptions for expected outcomes (invalid bid, sold-out listing, forbidden action) hides
control flow, breaks exhaustiveness, and tempts leaking internals into HTTP responses.

## Decision
- `Result<T>` sealed interface with `Ok`/`Err`; `DomainError(code, message, status, violations)`.
- Application use cases return `Result`; controllers unwrap and return `ResponseEntity`.
- A single `@RestControllerAdvice` renders `application/problem+json` with a stable `code` from
  `contracts/error-codes.md`, `instance` = correlation id, and no stack traces.
- Exceptions remain for infrastructure faults (I/O, serialization) and programming errors → 500 with
  `MARKETPLACE_INTERNAL_ERROR`.
- A test asserts every `DomainError` code is registered and every registered code is used.

## Alternatives considered
- Exceptions + `@ExceptionHandler` per error type: rejected — exception-per-rule explosion and no
  compile-time exhaustiveness.
- `Either<L,R>` library: rejected — adds a dependency for a 20-line type.
- Returning nulls/sentinels: rejected — unrepresentable failures.

## Consequences
- Controllers stay thin and mapping is uniform, which makes frontend error handling deterministic.
- Nested results require small composition helpers (`map`, `flatMap`, `combine`).
- Validation still uses Jakarta Bean Validation at the API edge; violations are converted into one
  `DomainError` so clients see one error shape.
