# ADR-001 — Java 21 / Spring Boot modular monolith with Spring Modulith and Maven

- Status: accepted decision; included in candidate `marketplace-v2-baseline-4` (pending package approval), 2026-12-13.
- Date: 2026-12-13 · Deciders: Solution Architect, Tech Lead
- Requirements: SRC-2 "Modular monolith design with SpringModulith"; SRC-1 "modern JAVA for backend";
  NFR-003…NFR-006, NFR-010, NFR-014

## Context
The organisation standard is Java, and the MVP has one deployable business capability (a marketplace)
with strongly coupled transactional rules (bid → auction close → order → payment → ledger → rating).
Splitting into services would add distributed transactions and operational cost without a demonstrated
need. SRC-2 explicitly asks for a modular monolith with Spring Modulith, and module boundaries must be
verifiable rather than a naming convention.

## Decision
Build one Spring Boot 3.3 application on Java 21, packaged as a single jar and container image, organised
as package-by-feature modules with four layers per module (`api → application → domain ← infrastructure`).
Use Spring Modulith to declare and verify module boundaries, and ArchUnit for layer and inheritance rules.
Use Maven with a single module.

## Alternatives considered
- Microservices per bounded context: rejected — distributed consistency for bid/order/payment, no scaling
  evidence, higher operational burden for the team size implied by the brief.
- Quarkus/Micronaut: viable, rejected because the organisation standard and known-how are Spring.
- Multi-module Maven build: rejected for baseline 1 — slows the loop and encourages layer-first modules;
  revisit if module count or build time grows.
- Plain package-by-feature without Spring Modulith: rejected — SRC-2 explicitly requires Spring Modulith
  and verifiable boundaries.

## Consequences
- One transaction can cover bid, close, order, ledger and rating writes.
- Spring Modulith's `ApplicationModules.of(...).verify()` runs in the build; a module cycle or illegal
  dependency fails the build.
- The scheduler runs in-process; a single active instance is an accepted limitation (EXC-09, ADR-006).
- Scaling is vertical or by read replicas, sufficient for the stated workload.
