# Phase 2 employment lifecycle

The Phase 2 API creates employment relationships in `ACTIVE` status only. An
active relationship has no end date. An `ENDED` relationship must have an end
date on or after its start date. These invariants are enforced in the Java
domain and in Liquibase changeset 005.

The partial unique index on `(tenant_id, person_id)` where `status = 'ACTIVE'`
is the concurrency-safe authority for at most one active employment per person
per tenant. Application pre-checks improve the response, but do not replace the
database constraint.

Termination and rehire transitions are deferred. They require separate product
approval and future append-only audit semantics. No termination, rehire, update,
delete, or reactivation endpoint is part of Phase 2. Rehire can only be
considered after a prior relationship has been ended by an approved workflow.
