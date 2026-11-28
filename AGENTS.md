
# Zimesfield People — Engineering Instructions

## Product
Zimesfield People is a Nigeria-first HRMS for SMEs
with 10–500 employees, with international expansion
planned later.

The product includes core HR, employee lifecycle,
leave, attendance, compensation, payroll, recruitment,
performance, reporting and compliance.

## Architecture
- Java 21
- Spring Boot
- Spring Modulith
- Modular monolith
- Hexagonal architecture
- Domain-driven design
- CQRS where it adds value
- PostgreSQL 16+
- Liquibase for schema migrations
- WebFlux and R2DBC only
- Keycloak for identity and authentication
- REST APIs documented with OpenAPI

## Non-negotiable engineering rules
- Do not use JPA or Hibernate.
- Do not introduce JDBC repositories.
- Do not call block() in reactive application code.
- Do not put framework dependencies in domain models.
- Do not access another module's repositories directly.
- Use explicit module APIs and internal domain events.
- Use database transactions appropriately.
- Every migration must be forward-only and reviewed.
- Never modify an already-applied migration.
- Do not commit secrets, credentials or private keys.

## Multi-tenancy
- Every tenant-owned record must be tenant-scoped.
- Never trust tenant IDs supplied by clients without
  validating the authenticated tenant context.
- Enforce tenant boundaries in application services.
- Use PostgreSQL constraints and RLS as defence in depth.
- Add cross-tenant access tests for sensitive operations.

## Payroll and financial controls
- Use BigDecimal for monetary calculations.
- Never use floating-point arithmetic for money.
- Rules must be effective-dated and versioned.
- Calculations must be deterministic and reproducible.
- Preserve calculation inputs and outputs as snapshots.
- Require approval before payroll finalisation.
- Support idempotency, reconciliation and reversals.
- Never invent Nigerian tax or statutory rates.
- Use only legally validated and approved rule versions.

## Testing
- Unit-test domain behaviour.
- Integration-test R2DBC persistence.
- Test module boundaries.
- Test tenant isolation.
- Test API validation and error handling.
- Test payroll rounding, boundaries and reproducibility.
- Run all relevant tests before reporting completion.

## Workflow
1. Inspect the repository before changing anything.
2. Explain the intended approach.
3. Identify affected modules and files.
4. Request approval for architectural changes.
5. Implement only the assigned task.
6. Run tests and report exact results.
7. Summarise changes, risks and follow-up work.

## Permissions
- Never merge a pull request.
- Never deploy without explicit approval.
- Never execute destructive database operations
  without explicit approval.
- Never modify secrets or production credentials.
- Never change approved product requirements silently.
