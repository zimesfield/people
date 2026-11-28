# Zimesfield People — Phase 1 Architecture Approval Review

**Review date:** 2026-11-28
**Purpose:** Consolidated approval record before feature implementation.
**Scope:** Architecture, technical compatibility, identity, tenant boundaries, initial schema, API conventions, and CI. This is a proposal and review artifact; it does not authorize deployment, Keycloak configuration, RLS activation, or production data handling.

## Decision labels

- **APPROVED** — the project owner has approved the architectural direction; detailed feature policy may still require review.
- **PROPOSED** — a specific design recommendation is ready for review but is not yet approved.
- **REQUIRES CONFIRMATION** — the project owner must choose or confirm the decision.
- **REQUIRES TECHNICAL PROOF** — implementation evidence and tests are required before enabling or relying on the decision.
- **DEFERRED** — explicitly deferred until production readiness and qualified review.

Approval in this document is only what is marked **APPROVED** in the preliminary decisions supplied by the project owner. Other rows remain proposals or gates.

## 1. Proposed technical architecture

**APPROVED — modular monolith and hexagonal module structure.** One deployable Java application with Spring Modulith boundaries, domain-oriented packages, explicit module APIs, and adapter-driven infrastructure. Keep domain types free of Spring types. Use CQRS only when a use case benefits from separating read and write models. Do not split services or add a message broker in the foundation.

```text
backend/src/main/java/com/zimesfield/people/
├── ZimesfieldPeopleApplication.java
├── identity/                 # Keycloak token validation and identity API
│   ├── api/
│   ├── application/
│   ├── domain/
│   └── adapter/{in,out}/
├── tenancy/                  # Membership, tenant selection, scoped roles/context
│   ├── api/
│   ├── application/
│   ├── domain/
│   └── adapter/{in,out}/
├── organisation/             # Tenant-owned legal entities
│   ├── api/
│   ├── application/
│   ├── domain/
│   └── adapter/{in,out}/
└── shared/                   # ULID and technical cross-cutting support only
    ├── identifier/
    └── adapter/{in,out}/
```

The module packages are direct children of the application package. Each module owns its repositories and schema changes; another module calls its exposed API or reacts to an internal domain event. Planned future modules are employee, leave, attendance, compensation, recruitment, performance, reporting, and compliance. Payroll is explicitly outside this foundation; payroll permission names below are authorization design only.

**APPROVED — platform direction:** Java 21; Spring Boot; Spring Modulith; Maven; Spring WebFlux; R2DBC PostgreSQL; PostgreSQL 16+; Liquibase; OAuth2 Resource Server for Keycloak JWTs; Springdoc OpenAPI. Do not use JPA, Hibernate, or JDBC repositories. JDBC is present only for Liquibase migration execution. Exact dependency versions remain subject to confirmation below.

## 2. Framework versions and compatibility verification

**APPROVED — exact tested framework set:**

| Component | Version | Evidence and status |
|---|---:|---|
| Java | 21 (local verification used 21.0.8) | Compiled with `--release 21`; Boot 4.1 requires Java 17+ and supports Java 21. |
| Spring Boot | 4.1.3 | Released 2026-11-20 and available from Maven Central. Spring Boot 4.1 is listed as actively maintained. See [release announcement](https://spring.io/blog/2026/11/20/spring-boot-4-1-3-available-now/) and [supported versions](https://github.com/spring-projects/spring-boot/wiki/Supported-Versions). |
| Spring Modulith | 2.1.3 | Stable release on the 2.1 line, whose GA was upgraded to Spring Boot 4.1; patch 2.1.3 was announced 2026-11-19. The docs now list 2.2.0 as latest stable, so 2.1.3 is not the newest line. See [2.1 release notes](https://github.com/spring-projects/spring-modulith/releases) and [2.1.3 announcement](https://spring.io/blog/2026/11/19/spring-modulith-2-2-ga-2-1-3-and-2-0-10-released/). |
| Springdoc OpenAPI | 3.2.1 | Official compatibility table says 3.2.x runs with Boot 4.1.x; 3.2.1 was built against Boot 4.2 and explicitly runs on Boot 4.1. OpenAPI generation passed locally. See [Springdoc compatibility matrix](https://springdoc.org/index.html#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot). |
| WebFlux, Security, R2DBC, Liquibase starters | Boot-managed 4.1.3 | Resolved from Spring Boot parent/BOM; successful compilation and context startup. |

**COMPATIBILITY EVIDENCE / residual risk:** the [Spring Modulith 2.1 appendix](https://docs.spring.io/spring-modulith/reference/2.1/appendix.html#appendix-compatibility) published compatibility matrix is stale and does not list the 2.x GA line. The official 2.1 GA release notes state that the line upgraded to Boot 4.1. The exact project combination compiled, started, passed Modulith boundary verification, and generated `/v3/api-docs`; this is project evidence, though not a replacement for a corrected vendor matrix. Springdoc’s own matrix states that 3.2.x runs on Boot 4.1.x and that 3.2.1 was built against Boot 4.2; this project verified it against 4.1.3. Boot 4.1 is actively maintained, but Boot 4.2.0 and Modulith 2.2.0 are now released. The owner has approved the exact tested set; retain this evidence and rerun compatibility checks on upgrades.

### Maven declarations and resolved dependency analysis

**PROPOSED — versions managed by the Boot parent or explicit library version properties; no conflict-forcing overrides.** The declarations currently in `backend/pom.xml` are:

| Dependency declaration | Version/scope strategy |
|---|---|
| `org.springframework.boot:spring-boot-starter-webflux` | Boot parent 4.1.3 |
| `org.springframework.boot:spring-boot-starter-data-r2dbc` | Boot parent 4.1.3 |
| `org.postgresql:r2dbc-postgresql` | Boot parent 4.1.3 dependency management |
| `org.springframework.boot:spring-boot-starter-validation` | Boot parent 4.1.3 |
| `org.springframework.boot:spring-boot-starter-security` | Boot parent 4.1.3 |
| `org.springframework.boot:spring-boot-starter-oauth2-resource-server` | Boot parent 4.1.3 |
| `org.springframework.boot:spring-boot-starter-actuator` | Boot parent 4.1.3 |
| `org.springframework.boot:spring-boot-starter-liquibase` | Boot parent 4.1.3; brings JDBC migration infrastructure |
| `org.postgresql:postgresql` | Boot-managed; runtime scope for Liquibase |
| `org.springdoc:springdoc-openapi-starter-webflux-ui` | 3.2.1 |
| `org.springframework.modulith:spring-modulith-bom` | 2.1.3 imported BOM |
| `org.springframework.modulith:spring-modulith-starter-core` | BOM-managed 2.1.3 |
| `org.springframework.boot:spring-boot-starter-test` | Boot parent 4.1.3; test scope |
| `org.springframework.boot:spring-boot-starter-data-r2dbc-test` | Boot parent 4.1.3; test scope |
| `org.springframework.modulith:spring-modulith-starter-test` | BOM-managed 2.1.3; test scope |
| `org.springframework.security:spring-security-test` | Boot parent 4.1.3; test scope |
| `org.testcontainers:testcontainers-postgresql` | Boot-managed 2.0.5; test scope |
| `org.testcontainers:testcontainers-junit-jupiter` | Boot-managed 2.0.5; test scope |

Verified dependency-tree highlights: Spring Framework and Boot artifacts 4.1.3; Spring Modulith artifacts 2.1.3; Springdoc artifacts 3.2.1; `r2dbc-postgresql` 1.1.3.RELEASE; R2DBC Pool 1.0.2.RELEASE; R2DBC SPI 1.0.0.RELEASE; Reactor 3.8.9; Liquibase 5.0.4; PostgreSQL JDBC driver 42.7.14; Testcontainers 2.0.5; Jackson Databind/Core 3.1.8.

The following is a **resolved dependency-tree excerpt**, grouped to show framework roots and the compatibility-sensitive transitive libraries; versions are Maven’s resolved values, not recommendations inferred from version names:

```text
com.zimesfield:people:0.1.0-SNAPSHOT
+- org.springframework.boot:spring-boot-starter-webflux:4.1.3
|  +- org.springframework.boot:spring-boot-starter-jackson:4.1.3
|  |  \- tools.jackson.core:jackson-databind:3.1.8
|  |     \- tools.jackson.core:jackson-core:3.1.8
|  \- Spring Boot WebFlux/Reactor Netty components:4.1.3
+- org.springframework.boot:spring-boot-starter-data-r2dbc:4.1.3
|  \- io.r2dbc:r2dbc-pool:1.0.2.RELEASE
+- org.postgresql:r2dbc-postgresql:1.1.3.RELEASE
|  +- io.r2dbc:r2dbc-spi:1.0.0.RELEASE
|  \- io.projectreactor:reactor-core:3.8.9
+- org.springframework.boot:spring-boot-starter-{validation,security,
|  oauth2-resource-server,actuator,liquibase}:4.1.3
|  \- org.liquibase:liquibase-core:5.0.4
+- org.postgresql:postgresql:42.7.14 (runtime; Liquibase JDBC driver)
+- org.springdoc:springdoc-openapi-starter-webflux-ui:3.2.1
|  \- springdoc-openapi-starter-{webflux-api,common}:3.2.1
+- org.springframework.modulith:spring-modulith-starter-core:2.1.3
|  +- spring-modulith-{api,apt,moments}:2.1.3
|  \- spring-modulith-core:2.1.3 (runtime)
+- org.springframework.boot:spring-boot-starter-test:4.1.3 (test)
+- org.springframework.boot:spring-boot-starter-data-r2dbc-test:4.1.3 (test)
+- org.springframework.modulith:spring-modulith-starter-test:2.1.3 (test)
|  \- spring-modulith-docs:2.1.3 -> Structurizr ->
|     com.fasterxml.jackson.core:jackson-annotations:2.21 (test path)
+- org.testcontainers:testcontainers-{postgresql,junit-jupiter}:2.0.5 (test)
```

This excerpt comes from filtered Maven `dependency:tree` output for the listed groups; it is not a vendored lockfile. The full resolved tree is reproducible using the command below and should be rechecked when the POM changes.

**Jackson 2/Jackson 3:** Boot 4.1 uses Jackson 3 (`tools.jackson`); Springdoc 3.2.1 also uses Jackson 3. The resolved tree contains `com.fasterxml.jackson.core:jackson-annotations:2.21` transitively on the test documentation path via Structurizr/Spring Modulith docs. It does not introduce Jackson 2 databind or a second runtime JSON mapper. No version override or Jackson 2 compatibility shim is configured. Keep the isolated Jackson 2 annotation dependency under review if it reaches runtime scope through a future dependency change.

**Verification performed:**

```sh
cd backend
./mvnw --batch-mode --no-transfer-progress dependency:tree
./mvnw --batch-mode --no-transfer-progress verify
```

`verify` passed on Java 21: 14 tests, no failures, errors, or skipped tests. It compiled the application, started the application context, generated OpenAPI at `/v3/api-docs`, ran Spring Modulith boundary tests, and ran PostgreSQL 16 Testcontainers persistence and tenant-session tests. The broad dependency tree can be inspected with `dependency:tree`; the exact key versions above are resolved from that tree. No dependency versions were forcibly overridden.

## 3. Tenant and organisation relationship

**APPROVED — a customer tenant is distinct from its legal entities.** One tenant may own zero or more organisations; each organisation has exactly one owning tenant. One authenticated person may hold active memberships in multiple tenants. Roles attach to the tenant membership, not globally to the identity or organisation.

```mermaid
erDiagram
    USER_IDENTITY ||--o{ TENANT_MEMBERSHIP : joins
    TENANT ||--o{ TENANT_MEMBERSHIP : has
    TENANT ||--o{ ORGANISATION : owns
    TENANT_MEMBERSHIP ||--o{ MEMBERSHIP_ROLE : grants
    TENANT_MEMBERSHIP ||--o{ MEMBERSHIP_PERMISSION_GRANT : explicitly_grants
    PERMISSION_CATALOG ||--o{ ROLE_PERMISSION : defines

    USER_IDENTITY {
        varchar identity_id PK
        varchar issuer UK
        varchar subject UK
    }
    TENANT {
        varchar tenant_id PK
        varchar name
        varchar status
    }
    TENANT_MEMBERSHIP {
        varchar membership_id PK
        varchar tenant_id FK
        varchar identity_id FK
        varchar status
    }
    ORGANISATION {
        varchar organisation_id PK
        varchar tenant_id FK
        varchar business_key
        varchar legal_name
    }
    MEMBERSHIP_ROLE {
        varchar membership_id PK,FK
        varchar tenant_id FK
        varchar role PK
    }
    ROLE_PERMISSION {
        varchar role PK
        varchar permission_id PK,FK
    }
    PERMISSION_CATALOG {
        varchar permission_id PK
        varchar description
    }
    MEMBERSHIP_PERMISSION_GRANT {
        varchar membership_id PK,FK
        varchar permission_id PK,FK
        varchar tenant_id FK
    }
```

Tenant-owned foreign keys include `tenant_id`, including the membership-role → membership relationship, so a role cannot be attached across tenant boundaries. Organisation `business_key` is unique within a tenant. Cross-tenant global employee/person identity semantics are not part of the initial schema and need a later explicit design.

## 4. Keycloak authentication and tenant selection

**REQUIRES CONFIRMATION — authentication authority/configuration:** provisionally use the existing `zimesfield` realm and a dedicated `zimesfield-people` client. Keycloak authenticates; People’s database alone is authoritative for People memberships and application permissions. Realm ownership/deployment is not yet verified. No realm/client configuration is authorized by this proposal.

### Configuration proposal and facts to confirm

| Setting | Proposal / required confirmation |
|---|---|
| Issuer | Exact issuer URI, expected shape `https://<host>/realms/zimesfield`; confirm canonical URL, reverse-proxy path, TLS certificate and realm ownership. |
| JWKS | Realm’s HTTPS `protocol/openid-connect/certs` endpoint or issuer discovery. Confirm reachable from application runtime and rotation/network policy. |
| Audience | Require a People API audience such as `zimesfield-people-api`. Confirm an audience mapper adds it to People access tokens; `azp`/client ID alone is not a substitute for an `aud` check. |
| Client ID | Dedicated `zimesfield-people`; do not reuse unrelated clients. |
| Client type | Confirm UI topology. If a browser SPA is the OAuth client, prefer public client + Authorization Code with PKCE, no client secret. If a server-rendered/BFF topology is chosen, use a confidential client with secret held in an approved secret store. Do not configure until topology is confirmed. |
| Redirect URIs | Exact approved development, staging and production callback URIs only; no broad wildcard. Confirm frontend/BFF URLs and callback paths. |
| Logout URIs | Exact post-logout redirect URI list; coordinate front-channel/back-channel logout requirements with the frontend. |
| Web origins | Exact browser origins only; avoid `*`. Confirm each environment’s origin and CORS model. |
| Identity mapping | Use validated token `(iss, sub)` as stable external key, mapped to People `user_identity.identity_id`. Do not key identities by email or display name. |
| Claims | Validate signature/JWKS, exact issuer, expiry/not-before through standard validators, and configured audience. Use `sub` and `iss`; do not accept a client-supplied tenant as authorization proof. Realm roles are not People permissions. |
| Token/session claims | Confirm required access-token claims and formats: `iss`, `sub`, `aud`, `exp`, `nbf`; decide whether `auth_time` and `acr` (or an agreed equivalent) will evidence step-up for privileged actions. Confirm `azp` expectations, signing algorithms, access/refresh token lifetimes, clock-skew, key rotation and logout/revocation behavior. Do not put authoritative People tenant roles in realm roles or trust a tenant claim. |

**Exact confirmation checklist:** legal/team owner of the `zimesfield` realm; who operates each dev/staging/production Keycloak deployment and who can change it; Keycloak version and canonical external base URL; exact discovery issuer and JWKS URLs per environment and their TLS/network reachability; signing algorithm and rotation/key-overlap process; `zimesfield-people` client owner; UI topology and public PKCE SPA versus confidential BFF choice; exact client ID and allowed OAuth flows; exact redirect/callback and post-logout URIs per environment; exact web origins and CORS origins; audience value (proposed `zimesfield-people-api`) and who owns its mapper; token claim contract and lifetimes; step-up claim/assurance contract; logout/back-channel logout and revocation expectations; secret storage owner if a confidential client is selected. Confirm values without posting client secrets or private signing material. No client/realm changes are proposed before those answers.

### Configurable JWT validation (application-side only)

**PROPOSED for Phase 1:** read the expected issuer, JWKS URI, API audience, allowed signing algorithms and clock skew from external configuration (for example, `PEOPLE_SECURITY_JWT_ISSUER_URI`, `PEOPLE_SECURITY_JWT_JWKS_URI`, `PEOPLE_SECURITY_JWT_AUDIENCE`, `PEOPLE_SECURITY_JWT_ALLOWED_ALGORITHMS`, and `PEOPLE_SECURITY_JWT_CLOCK_SKEW`). Values remain unset until confirmed; do not hard-code guessed URLs or accept any issuer/audience by default. Deployed profiles require non-empty issuer, JWKS and audience values and fail startup when missing. Missing values never switch the resource server to permit-all. Local automated tests use test-only keys/decoder configuration that cannot be activated in deployed profiles.

Validate signature against the configured trusted JWKS, exact `iss`, required People API audience, `exp`, `nbf`, non-empty `sub`, and an explicit signing-algorithm allowlist. Bound clock skew; do not use email, `azp`, realm roles or any tenant claim as permission proof. Step-up claims remain configurable and unusable until the Keycloak owner confirms their semantics. This configures the People application only; it does not modify Keycloak, its clients or authentication flows.

### Tenant-selection flow

```text
Browser/client -> Keycloak: authenticate with dedicated People client
Browser/client -> People: GET /api/v1/me/tenants (Bearer access token)
People: validate token -> map (iss, sub) -> query active People memberships and roles
People -> client: active tenant choices
Client -> People: POST /api/v1/session/tenant { tenantId }
People: validate token again -> verify tenant membership is ACTIVE -> read People roles
People -> client: validated tenant identity/name/roles
```

Unauthenticated calls receive 401; inactive/revoked or non-member tenant selections receive 403. A submitted tenant ID is a selector only. No trusted tenant context exists until the backend validates that membership in People storage. A tenant claim alone never authorizes a selection.

### Recommended stateless tenant-selection design

**PROPOSED — request-carried selector with membership validation on every tenant-scoped request.** `POST /api/v1/session/tenant` confirms a tenant choice and returns the validated tenant/role summary for the client UI. The backend does not create a server session or mint a tenant-authorizing token. The client includes the selected ID on each tenant-scoped call, preferably in a documented `X-Tenant-ID` header; the ID is still untrusted input and is only a lookup selector.

For **every** request to a tenant-scoped endpoint, middleware/application boundary must:

1. Validate the bearer token signature, issuer, audience, and time claims.
2. Resolve the People identity by `(iss, sub)`.
3. Read the submitted tenant ID and fetch its current active membership and current roles from the People database. Reject absent, inactive, or revoked membership with 403; never fall back to a tenant claim or previous request’s context.
4. Build an immutable request-scoped `ValidatedTenantContext` from the authenticated identity, tenant, membership and current roles. Pass it explicitly to application services; do not store it in a singleton, thread-local, or unvalidated Reactor context value.
5. Scope all database operations with that tenant ID and execute tenant-owned work in the transaction context. Only when separately approved and proven may the transaction set the RLS GUC.

The selection is stateless: no server session fixation or tenant-session persistence is introduced; role/membership revocation is reflected on the next request; the API remains horizontally scalable. Costs and risks: each request incurs membership/role lookup (cache only with an explicit short TTL and revocation strategy); a forged or stale ID can still be submitted but must fail membership validation; intermediaries/logging must avoid leaking sensitive selector values unnecessarily; the client must include the selector consistently. CORS must allow the custom header for browser clients. A changed tenant selection affects only later calls and must never mutate in-flight context.

**Alternatives:** (a) tenant ID in a `/tenants/{tenantId}/...` path is more explicit and naturally appears in resource identifiers, but still requires the same authorization check and can expose tenant IDs in logs/URLs; (b) server-side session cookie/BFF centralizes selection and can reduce repeated client plumbing, but adds session storage, CSRF, lifecycle and horizontal scaling concerns; (c) a signed short-lived tenant-context token reduces repeated membership reads but delays revocation unless backed by introspection/version checks and adds a second token lifecycle. The stateless per-request validation is recommended for the initial API.

**REQUIRES TECHNICAL PROOF before protected tenant endpoints:** prove the selector cannot skip validation on any route; confirm each membership/role check uses current database state; test tenant A/B alternating requests, concurrent requests, membership revocation between calls, multiple role memberships, invalid/missing selectors, and ensure no context leakage. If strict immediate revocation during a long transaction is required, define its transactional consistency/locking semantics. The current selection endpoint only validates and responds; it does not persist a session.

## 5. Initial tenant-scoped role/permission matrix

**PROPOSED — detailed catalogue and default role grants. REQUIRES YOUR CONFIRMATION before any protected business API or permission-administration API.** `Y` means tenant-wide; `Own` means only the authenticated user’s linked record and an explicit field allowlist; `Limited` means the stated administrative subset; `—` means no grant. “Exceptional grant only” is not a role grant: it requires a separately authorized, scoped, expiring grant and audit trail under Section 6. No permission is inherited merely because a user is an owner or administrator.

| Permission identifier | TENANT_OWNER | TENANT_ADMIN | HR_MANAGER | PAYROLL_MANAGER | EMPLOYEE |
|---|---|---|---|---|---|
| `tenant.read` — customer account display/settings summary | Y | Y | — | — | — |
| `tenant.settings.manage` — non-security tenant preferences | Y | Limited | — | — | — |
| `organisation.read` / `organisation.manage` — tenant legal entities and metadata | Y / Y | Y / Y | Y / — | — / — | — / — |
| `membership.read` — roster/basic membership status, no secrets or restricted fields | Y | Y | — | — | — |
| `membership.invite` — create invitation without privileged role | Y | Limited to ordinary roles | — | — | — |
| `membership.revoke` — revoke membership, subject to owner protection | Y | Limited; cannot target owner/admin | — | — | — |
| `role.assign.standard` — assign/revoke EMPLOYEE, HR_MANAGER, PAYROLL_MANAGER | Y | Limited to own authority | — | — | — |
| `role.assign.admin` — grant/revoke TENANT_ADMIN | Y, step-up; configurable second-owner approval | — | — | — | — |
| `role.assign.owner` — grant/revoke TENANT_OWNER | Y, step-up; configurable second-owner approval | — | — | — | — |
| `membership.audit.read` — membership/role/permission events | Y | Y | — | — | — |
| `employee.read.basic` — work name/contact, organisation, job title and status | Y | Y | Y | Payroll-input allowlist only | Own allowlist |
| `employee.read.sensitive` — private contacts, address, DOB, emergency contacts, identifiers | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | Own approved fields only |
| `employee.document.read.restricted` — identity or other restricted documents | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | — by default |
| `employment.manage` — employment lifecycle, job, reporting line/status | Y | Y | Y | — | — |
| `compensation.read` — pay and effective-dated compensation history | Exceptional grant only | Exceptional grant only | Exceptional grant only | Payroll-input allowlist only | — |
| `compensation.manage` — create/change compensation | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | — |
| `bank_payment.read` — bank account/payment-routing details | Exceptional grant only | Exceptional grant only | Exceptional grant only | Exceptional grant only if future workflow proves need | — |
| `bank_payment.manage` — change verified bank/payment details | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | — by default |
| `export.employee.basic` — bulk export of basic employee data | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | — |
| `export.employee.sensitive` — export restricted employee fields/documents | Exceptional grant only | Exceptional grant only | Exceptional grant only | — | — |
| `export.compensation` / `export.bank_payment` — financial export | Exceptional grant only | Exceptional grant only | Exceptional grant only | Exceptional grant only only if future workflow proves need | — |
| `leave.policy.manage`, `leave.request.decide`, `leave.balance.manage` — future leave administration | Y | Y | Y | — | — |
| `leave.request.read` — other employees’ requests | Y | Y | Y | — | — |
| `attendance.read` / `attendance.manage` — future tenant attendance | Y / Y | Y / Y | Y / Y | Payroll-input allowlist / — | — / — |
| `self.profile.read` / `self.profile.update` — own approved fields only | Own / Own | Own / Own | Own / Own | Own / Own | Own / Own |
| `self.leave.manage`, `self.leave_balance.read`, `self.attendance.read` — own records | Own | Own | Own | Own | Own |
| `self.compensation.read` / `self.payroll_statement.read` — own released statement only | Own | Own | Own | Own | Own |
| `self.bank_payment.read.masked` / `self.bank_payment.manage` — own financial data | — / — | — / — | — / — | — / — | — / — |
| `payroll.prepare` — eventual preparation capability | — | — | — | Proposed, subject to workflow | — |
| `payroll.approve` / `payroll.finalise` — eventual controls | No default role mapping; workflow-specific assignment required | No default role mapping | No default role mapping | No default role mapping | — |

Sensitive employee, document, compensation, bank/payment, and every export permission are distinct catalogue entries. None is included in the default `TENANT_OWNER`, `TENANT_ADMIN`, or `HR_MANAGER` role mapping. HR business access, if separately approved, is a narrow exceptional grant with explicit data purpose and scope. View permission never implies export. Bank/payment permissions have no initial grant, including self-service; masked self-view or employee-initiated changes require separate fraud-control review. Payroll preparation receives only a minimal approved input projection and does not confer general compensation, bank detail, or employee sensitive-data access.

### Data scope definitions and mandatory guards

- **Restricted data and exports:** treat employee-sensitive fields, restricted documents, compensation, bank/payment data and exports as separate permission classes. No role receives them implicitly. Exceptional grants are purpose-bound, field/organisation-scoped where possible, time-limited, attributable, reviewed and independently approved. Export grants additionally require a stated purpose, bounded dataset/row count, and an audit event; they do not arise from read permissions.
- **Compensation:** base/variable pay, rates, allowances, deductions and effective-dated history. It is not part of owner, admin or HR role authority by default. A separately approved grant is required for access. Payroll preparation, if later implemented, consumes a minimum approved projection rather than receiving `compensation.read` automatically. Self disclosure is limited to an employee’s released statement.
- **Bank/payment data:** account and routing details are a separate high-risk category. There is no default read, change, export or self-service permission in this foundation. Any future grant must include verification, notification, audit and change-control safeguards approved for that feature.
- **Self-service:** target record is resolved from authenticated identity to its linked employee record; the client cannot choose another employee ID. Field-level allowlists exclude role, tenant, manager, employment status, compensation, payroll inputs and other privileged fields from self-update. A user acting as a manager/HR operator must not use self-service to bypass workflow approval for their own record.
- **Membership administration:** Tenant Admin can only manage ordinary memberships/roles below its own authority. Only Tenant Owner can grant/revoke owner/admin roles. Step-up authentication and audit logging are always required. Second-owner approval is a configurable security policy, recommended enabled by default; only a centrally controlled security policy may change it, not a tenant administrator. No operation may remove, disable or demote the last active owner, regardless of the setting. A user cannot grant a role to themselves or elevate their own authority. If only one owner exists, owner transfer must add and confirm a replacement owner before demotion/removal. Granting an exceptional sensitive permission is separate from role administration and requires independent authorization; owner/admin status alone cannot grant it.
- **Employment/compensation/leave decisions:** changes to a caller’s own employment or compensation and decisions on their own leave request are denied by default, even if another role grants the operation. Sensitive changes require actor attribution and audit event. Exact second-person review rules remain a policy decision.

### Payroll separation of duties (policy proposal only)

**PROPOSED — apply conflicts to the actions/items an actor influenced, rather than blanket-blocking a batch because it contains an employee’s ordinary salary.** An actor may not approve their own compensation change or an individual payroll adjustment they requested, entered, changed, or are the subject of. A manager’s unchanged ordinary salary appearing as a regular line in a batch does not, by itself, disqualify that manager from approving the batch. The batch approval must still display/audit item-level changes and ensure no conflicted compensation change or adjustment is smuggled into the batch. Any changed salary/adjustment affecting the approver is excluded from their approval authority and must be routed to a different approver under the eventual workflow.

Proposed minimum run controls: a preparer may not approve the run they prepared; an authorized approver may approve a batch containing their unmodified ordinary salary if no item-level conflict applies; finalisation requires an approved, unchanged run and an authorized actor. Whether approver and finaliser must be distinct actors is **REQUIRES CONFIRMATION during payroll workflow approval**. Recommendation: require a separate finaliser for a high-assurance four-eyes workflow; allow the approver to finalise only if the approved workflow explicitly chooses a combined approval/finalisation step and preserves an immutable approval snapshot. In either option, finalisation cannot be done by the preparer if the workflow requires distinct preparation and approval.

Evaluate these rules against the union of a user’s roles and explicit grants; multiple roles never waive an item-level or actor-level conflict. Retain immutable actor IDs and timestamps for preparation, approval, individual adjustment/compensation change, and finalisation. Payroll permission names in the matrix do not implement payroll calculations or workflows.

**REQUIRES TECHNICAL PROOF before payroll authorization is enabled:** test a multi-role user; self-approval of compensation changes and individual payroll adjustments; manager approval of a batch containing their unchanged ordinary salary; a batch containing a change to the approver’s own compensation; preparer versus approver; finalisation before/after approval; chosen approver/finaliser distinctness; retries/idempotency; actor identity tampering; and concurrent approvals. **REQUIRES CONFIRMATION:** approve the final payroll workflow policy, including whether approver and finaliser must differ.

### Sensitive actions and separation of duties

- Payroll preparation is assigned to `PAYROLL_MANAGER`; approval/finalisation capabilities are separate from that role and require an explicit workflow policy. No tenant administration role implies sensitive employee or compensation access.
- **REQUIRES TECHNICAL PROOF:** authorization must evaluate combined roles and explicit grants and enforce item-level self-approval restrictions. A regular, unchanged salary line in a manager’s batch is not itself a conflict.
- **REQUIRES CONFIRMATION:** final payroll workflow must decide approver/finaliser distinctness and the approval route for an approver’s own compensation changes/individual adjustments.
- Sensitive actions needing explicit policy before implementation: owner-role grants/removal and last-owner protection; membership and role changes; employment status changes; compensation changes; leave decisions/balance adjustments; payroll approval/finalisation. Add field-level scope, self-approval behavior, audit expectations, and any second-person rule for each.

## 6. Proposed initial database tables and relationships

**APPROVED — preserve the identity/tenant foundation in 001.** The 001 changeset currently defines `user_identity`, `tenant`, `organisation`, `tenant_membership` and the current `membership_role` projection. Audit, bootstrap-invitation, permission-catalogue/resolver and other additive objects below are Phase 1 proposals and must be created only in new forward-only changesets.

| Table | Purpose and key columns | Constraints / notes |
|---|---|---|
| `user_identity` | Local `identity_id`; external `issuer`, `subject`; optional email/display name; audit timestamps/actors | Unique `(issuer, subject)`; existing 001 uppercase ULID check must be tested against platform IDs. Email is descriptive, not identity key. |
| `tenant` | Customer account: `tenant_id`, name, status | Lifecycle status; existing 001 uppercase ULID check must be tested against platform IDs; audit fields. |
| `organisation` | Tenant-owned legal entity: ID, tenant ID, tenant-local business key, legal/display names, status | FK to tenant; unique `(tenant_id, business_key)` and `(organisation_id, tenant_id)` for tenant-inclusive downstream FKs; audit fields. |
| `tenant_membership` | Tenant-to-identity membership: membership ID, tenant ID, identity ID, status | Unique `(tenant_id, identity_id)` and `(membership_id, tenant_id)`; FKs to tenant and identity; active/revoked status; audit fields. |
| `tenant_owner_invitation` | One-time pending owner invitation: tenant, intended issuer/subject, hashed verifier, expiry, status, requester/approver operator identities and request reference | Unique token hash; tenant-inclusive FK; index `(tenant_id, status, expires_at)`; never store raw token; only exact intended `(iss,sub)` can redeem. |
| `tenant_bootstrap_audit` | Append-only bootstrap request/approval/invitation/redemption events | Event/tenant, operator issuer+subject, intended owner issuer+subject, action, ticket/reference, UTC timestamp and correlation ID; no UPDATE/DELETE and no cascade. |
| `membership_role` | Current role grants for a membership: membership ID, tenant ID, role | Composite membership/tenant FK; role allow-list; `created_at`/`created_by`; composite key `(membership_id, role)`. |
| `permission_catalog` | `permission_code` PK, description, risk class, scope kind, `role_assignable`, active flag | People DB catalogue; restricted employee, document, compensation, bank/payment and export codes are exceptional-only and unavailable to role mapping. |
| `role_permission` | Current default role-to-permission policy mapping | PK `(role, permission_code)`; FK to catalogue and role allow-list; a database guard and tests forbid exceptional-only codes. Changed only by reviewed forward migration, never tenant role administration. |
| `membership_permission_grant` | Current exceptional entitlement projection: tenant, membership, permission, scope type/ID, purpose, grantor, independent approver, granted/expiry times | Tenant-inclusive membership FK; unique active grant over membership/permission/scope; finite expiry and no self-approval for restricted grants. Table is empty and runtime-non-writable until policy approval. |
| `membership_permission_audit` | Append-only `GRANTED`, `REVOKED`, `EXPIRED` entitlement events | Tenant/member, permission/scope, actor, approver, reason code, UTC time and request/correlation ID; no cascading deletion; runtime read-only until grant policy approval. |
| `membership_role_audit` | Append-only grant/revocation events for `membership_role` | Tenant/membership/role, action, actor, UTC time, request/correlation ID; normal runtime role has no `UPDATE`/`DELETE`. |

IDs use ULID values at the application boundary; core PostgreSQL IDs currently use the representation fixed by 001, pending the Section 7 interoperability gate. Timestamps use PostgreSQL `timestamptz` with UTC instants; Java time points use `Instant`. Mutable records have `created_at` and `updated_at`; actor fields are present where meaningful. Membership lifecycle is status-based; soft-delete is not universal. No employee, contract, payroll, document, or leave tables are proposed in this foundation.

### Role-grant state and audit proposal

**APPROVED — distinguish the current authorization projection from append-only role-grant/revocation history.** `membership_role` represents only the currently effective grant set. Revoke removes the active row inside a transaction. Add a separate append-only `membership_role_audit` with tenant, membership, role, action (`GRANTED`/`REVOKED`), actor identity, UTC event time, and request/correlation ID. A re-grant creates a new audit event; it does not rewrite history. Do not use soft deletion on the current projection as the only audit record. Membership status transitions should receive equivalent actor/time audit events.

**APPROVED — database-level write protection for role audit history:** use a distinct migration/owner role and normal application runtime role. Revoke `UPDATE` and `DELETE` on the audit table from `PUBLIC` and the runtime role; grant the runtime role only the required `SELECT` and `INSERT` privileges (and no table ownership, superuser, or `BYPASSRLS`). Migration credentials must not be used by application processes. A trigger that rejects update/delete may provide additional defense, but it does not replace least-privilege grants. Integration tests must `SET ROLE` to the same restricted runtime role and prove insert/read succeed while update/delete fail; test that no inherited group grant restores those privileges. A database superuser or migration owner can always alter controls, so credentials and audit exports require separate operational protection.

Alternative: make each grant/revoke interval a historical row with `valid_from`, `valid_to`, actor IDs and a partial unique index for one active role per membership. This keeps history in one table but complicates re-grants, unique constraints and current-role queries. The separate projection plus append-only event is easier to authorize/query and audit, but introduces transactional dual-write obligations (write both records atomically). The project owner approved the projection plus audit-history direction; column details and event schema remain implementation design, subject to transaction and privilege tests.

**PROPOSED — permission source and exceptional grants:** the People database catalogue and `role_permission` are authoritative. Role mappings contain only the ordinary grants approved in Section 5. Restricted permission codes must be marked `role_assignable = false`; a database guard and migration/integration tests prevent mapping them to general roles. Exceptional grants use the separate current projection plus append-only audit. Grants are tenant/member scoped, least-privilege, purpose-coded, expire, and record requester, independent approver and actor. Requester and approver must differ. Owner/admin status alone cannot grant restricted access. Revocation removes the projection row and appends `REVOKED` in one transaction, so the next authorization check denies access. Expiry is enforced at authorization time and does not depend on cleanup. No exceptional-grant API is exposed until its grant authority, step-up claim, independent approval, and notification rules are approved.

**PROPOSED for Phase 1:** include generic catalogue, role-mapping, exceptional-grant projection and immutable audit schema plus a deny-by-default resolver. Keep them empty for all unconfirmed privileged permissions; the runtime role has no write privilege for exceptional grants or role-permission policy; expose no grant-management endpoint. Actual privileged permission seeding/grant workflow remains gated on an approved matrix and grant policy. This proposal authorizes only the inert schema/resolution foundation after final scope approval.

### Timestamp and bootstrap ownership

**APPROVED — database-maintained `updated_at` with application-supplied actor attribution, subject to integration tests.** Keep `created_at` defaults as `CURRENT_TIMESTAMP` (`timestamptz`, stored as absolute instants). Add a reviewed PostgreSQL `BEFORE UPDATE` trigger for mutable business tables that assigns `NEW.updated_at = statement_timestamp()`, avoiding forgotten updates from R2DBC commands while giving all rows changed by one statement the same time. The application sets `updated_by` from the authenticated identity in the same SQL transaction. Do not use JVM local time or process-local timezone. Trigger naming/function reuse should be standardized in the migration conventions. Test trigger updates, multi-row statement consistency, timezone independence, and actor attribution.

Alternative: require every application update to set `updated_at = CURRENT_TIMESTAMP`; this is simpler and more portable but depends on every write path remembering the field. The trigger-maintained approach is now approved subject to tests. Actor-null/system actor semantics still require confirmation. The initial migration currently has timestamp defaults but no update triggers or bootstrap workflow.

### Secure bootstrap-owner process

**PROPOSED — no public first-user claim or tenant-owner self-service endpoint.** A tenant is created only through an operator-controlled provisioning use case that is not bound to a public HTTP route. Require an approved onboarding record, two distinct authorized provisioning operators (requester and approver), step-up authentication for both, and an audit record with ticket/reference, actor identities, target tenant, intended owner, and timestamp. The intended owner must already authenticate successfully; bind the pending invitation to that exact validated `(iss, sub)`, never to a request-supplied tenant ID, email match, or “first user” rule.

Provisioning creates a `PENDING_OWNER` tenant and a one-time, high-entropy invitation whose verifier is stored hashed, with an expiry, single-use state and rate-limited redemption. Redemption requires a valid JWT whose `(iss, sub)` exactly matches the intended identity. In one transaction, consume the invitation, create/resolve the People identity, activate the membership, grant only the `TENANT_OWNER` membership role, append membership/role audit events and activate the tenant. Replay, expiry, subject mismatch, already-used invitation, missing second approval, or concurrent redemption fails closed. The public application never accepts a caller’s claim that they own a tenant. Do not seed a default owner, store bootstrap passwords, or grant the application runtime role general tenant-creation privileges. Tenant `TENANT_OWNER` does not imply any sensitive employee, compensation, bank/payment or export permission; the role-permission mapping remains empty for unapproved permissions.

**REQUIRES CONFIRMATION before operational use:** who may act as provisioning operators, what evidence verifies customer ownership, how step-up and dual approval are attested before Keycloak deployment facts are confirmed, and the invitation expiry period. Acceptance tests must prove an unauthenticated user cannot create/claim a tenant, a different subject cannot redeem, replay/expiry/concurrent use fails, no owner is created before approval, and failed provisioning leaves no partial tenant/membership/audit state.

Retention, purge and legal-hold rules remain **DEFERRED**; do not add periods or behavior without qualified policy owners.

## 7. ULID storage recommendation

**REQUIRES TECHNICAL PROOF — the existing `001-tenant-identity-foundation` already encodes uppercase ULID text as PostgreSQL `varchar(26)` with an uppercase Crockford-pattern check. It is immutable and must not be edited.** Platform inspection found Profilenest tenant/user persistence entities expose `tenantId` as Java `String`, and the user mapper parses it with `Ulid.from(String)`; tenant generation delegates to `TenantId.generate()`. The modules declare `com.github.f4b6a3:ulid-creator`, but the persisted platform SQL type, collation, canonical case and generator/library version were not verified. Therefore the migration’s existing representation is the current schema baseline, not yet proven interoperable with the wider platform. Confirm the authoritative platform schema and round-trip representative existing IDs through People before declaring it final. If incompatible, propose a new forward-only conversion migration and obtain approval; never alter 001.

| Option | Storage / index behavior | Interoperability |
|---|---|---|
| Text (candidate) | 26 ASCII bytes per key (plus PostgreSQL tuple/varlena overhead); straightforward B-tree equality and prefix/range use; wider PK/FK indexes and joins than binary; lexical time ordering depends on canonical encoding and consistent collation. Use deterministic `C` collation where ordering is relied on. | Fits the observed Java `String` persistence boundary and `Ulid.from(String)` parser. Requires confirmation of persisted SQL type, case and collation before selecting `varchar(26)`. |
| Binary | 16 bytes per key; smaller PK/FK indexes and joins; application must convert to/from canonical ULID text. Ensure byte ordering implementation preserves the intended time ordering. | Requires adapters in APIs, logs, migrations, imports and all existing services; risk of byte-layout/endianness mismatch with platform representation. |

**REQUIRES CONFIRMATION + TECHNICAL PROOF:** platform owner to identify authoritative schema/migration and representative existing IDs, then confirm generator/library version, canonical case, PostgreSQL column type/collation, and any byte encoding/order contract. A compatibility test must round-trip existing platform IDs through People’s parser and the already-defined R2DBC/PostgreSQL `varchar(26)` representation without changing their canonical API string. If this fails, only a new forward migration can change the representation. Do not silently switch to UUID or binary.

## 8. Tenant enforcement and RLS strategy

**APPROVED — application and relational enforcement from the foundation; RLS remains disabled until all proof gates pass.** Every tenant-owned table and query will include a tenant key. Tenant-scoped unique keys and composite foreign keys prevent cross-tenant references. Application services derive authenticated identity from the verified token, validate membership in People storage, and scope each query/command by the validated tenant. Cross-tenant tests are required for every sensitive tenant-owned operation. Current schema has no RLS policies enabled.

### R2DBC transaction/session lifecycle

1. Resolve authenticated `(iss, sub)` from validated JWT.
2. Validate requested tenant against active People membership.
3. Run tenant-owned database work inside `TransactionalOperator` so Spring’s reactive transaction context binds the R2DBC connection.
4. On that transaction-bound connection execute `SELECT set_config('app.tenant_id', :tenantId, true)` (`true` is transaction-local), then execute all work through the same reactive transaction context.
5. Commit or roll back; PostgreSQL resets the local setting when the transaction ends. The tested driver reports the unset custom GUC as an empty string after transaction end, so eventual RLS predicates must use `NULLIF(current_setting('app.tenant_id', true), '')` and fail closed.
6. Reuse pooled connections only after transaction completion; never set tenant state at session scope and never rely on a connection-level `SET` that can survive pool return.

**REQUIRES TECHNICAL PROOF before RLS can be enabled:** the current PostgreSQL 16 tests verified transaction-local propagation, reset across alternating tenants on a single-connection pool, rollback cleanup, concurrent alternating transaction values, tenant-composite foreign keys, and membership behavior. They do not yet prove RLS policy enforcement because RLS is disabled. Before enabling it, add and pass all of:

- RLS enabled and forced on representative tenant tables; no-context and empty-context queries return no rows and reject writes.
- A restricted runtime role that neither owns protected tables nor has `BYPASSRLS`; test role is equivalent to deployment privileges.
- Tests run through actual repository/service paths for every tenant-owned table, proving the setup statement and query use the same transaction-bound connection.
- Same-connection alternating tenant A/B requests, high-concurrency interleaving, cancellation, exceptions before and after setup, rollback, timeout, and connection reuse after each path.
- Cross-tenant SELECT/INSERT/UPDATE/DELETE attempts, composite-FK checks, and negative testing against session-level tenant leakage.
- All transaction entry points and background jobs either establish an explicit validated tenant context or run with no tenant context and fail closed.
- Review policy expressions, migration rollout, break-glass/maintenance workflows, and pool sizing/transaction duration before production.

Until this gate passes, tenant isolation depends on application predicates plus database tenant-scoped constraints and tests. No tenant-owned business module should be added without those safeguards.

## 9. API conventions and examples

**APPROVED — public REST base `/api/v1`; OpenAPI at `/v3/api-docs`; RFC 9457 Problem Details.** No other API versioning scheme is introduced. The examples match the current tenant-session API skeleton; no protected HR business endpoints are part of the foundation.

List a user’s active tenant memberships:

```http
GET /api/v1/me/tenants
Authorization: Bearer <access-token>
```

```json
[
  { "tenantId": "01JQ9K8M4B3G7R2D6F5H8V1WXY", "tenantName": "Acme Group", "roles": ["HR_MANAGER"] }
]
```

Select/validate one membership:

```http
POST /api/v1/session/tenant
Authorization: Bearer <access-token>
Content-Type: application/json

{ "tenantId": "01JQ9K8M4B3G7R2D6F5H8V1WXY" }
```

```json
{ "tenantId": "01JQ9K8M4B3G7R2D6F5H8V1WXY", "tenantName": "Acme Group", "roles": ["HR_MANAGER"] }
```

Expected validation error (`application/problem+json`):

```json
{
  "type": "https://zimesfield.com/problems/validation",
  "title": "Request validation failed",
  "status": 400,
  "detail": "Request validation failed",
  "errors": [
    { "field": "tenantId", "code": "Pattern", "detail": "must match the tenant ID format" }
  ]
}
```

Expected inactive/non-member selection: `403 Forbidden`; unauthenticated: `401 Unauthorized`. **REQUIRES TECHNICAL PROOF:** the application exception handler already emits Problem Details for validation and `ResponseStatusException`, but Spring Security’s authentication entry point and access-denied handler must be explicitly verified/configured to return the same RFC 9457 media type/shape. API tests must cover 400, 401, 403, 404 and 500 handling without exposing internal details. The example validation wording is illustrative; actual Jakarta validation default messages can vary unless normalized.

## 10. CI workflow and verified action pins

**APPROVED — run on every pull request to `main` and push to `main`; least privilege `contents: read`.** The workflow runs Maven `verify` on Java 21 and PostgreSQL-backed Testcontainers tests. It includes module boundary checks, application-context/OpenAPI checks, R2DBC persistence, tenant isolation, Liquibase startup application, and an Enforcer rule banning JPA/Hibernate dependencies transitively.

| Action | Release | Exact pinned commit | Verification evidence |
|---|---|---|---|
| `actions/checkout` | v6.1.0 | `d23441a48e516b6c34aea4fa41551a30e30af803` | [Official release](https://github.com/actions/checkout/releases/tag/v6.1.0) identifies the tag/commit and GitHub verified signature (GPG key `B5690EEEBB952194`). |
| `actions/setup-java` | v6.2.0 | `77dd5b2ce225ea11469928ac317850245a74ae78` | [Official release](https://github.com/actions/setup-java/releases/tag/v6.2.0) identifies the tag/commit and GitHub verified signature (GPG key `B5690EEEBB952194`). |

These are immutable full-SHA references in `.github/workflows/backend-ci.yml`; tags appear as comments only. The actual workflow should be periodically reviewed against upstream releases. PostgreSQL 16 is started by Testcontainers on GitHub-hosted runners; no persistent database service or infrastructure is provisioned.

**PROPOSED — dependency vulnerability policy:** use the OWASP Dependency-Check Maven plugin, pinned as a Maven plugin (not an unpinned GitHub Action), with version `13.0.0` as verified against its [official release](https://github.com/dependency-check/DependencyCheck/releases/tag/v13.0.0) and [Maven plugin configuration](https://dependency-check.github.io/DependencyCheck/dependency-check-maven/configuration.html). Run it on every PR and main-branch build, analyze direct and transitive project dependencies, and publish JSON/SARIF reports. Set `failBuildOnCVSS=7.0` and `failOnError=true`; the official plugin documents both controls and supports CVSS-based build failure. Use NVD vulnerability data; protect the required `NVD_API_KEY` as an external CI secret and never commit it. Dependency-Check 13.0.0's bundled empty-key default fails NVD updates when no key is supplied; the upstream no-key fix is assigned to 13.0.1, so CI explicitly requires the secret while the approved scanner version remains 13.0.0.

Block merge for any unresolved Critical (CVSS >= 9.0), High (CVSS >= 7.0 and < 9.0), or known-exploited vulnerability regardless of score. Findings without a usable CVSS score require security-owner triage and block merge until classified. Critical findings have no risk-acceptance waiver; remediate or remove the affected dependency within 24 hours. High findings must be fixed before merge; a time-limited exception is allowed only with service-owner and security-owner approval, documented reachability/compensating controls and a tracking issue, expires within 30 days, and cannot cover authentication, tenant isolation, authorization, cryptography or known-exploited CVEs. Medium/Low findings are reported and triaged; target remediation within 30/90 days respectively. A false-positive suppression must identify the exact component/version/CVE, contain evidence and reviewer, and expire within 90 days; no wildcard suppressions. Scanner/data-source failure fails the gate rather than silently passing. License allow/deny policy remains a separate owner confirmation gate; it does not weaken CVE blocking. This proposed policy replaces the prior open question about CVE severity and exception handling.

## 11. Outstanding risks and approval register

| Decision / gate | Current position | Evidence / rationale | Remaining risk or next step | Status |
|---|---|---|---|---|
| Platform direction and exact versions: Java 21, Boot 4.1.3, Modulith 2.1.3, Springdoc 3.2.1, Maven, WebFlux, R2DBC, PostgreSQL, Liquibase | Use this tested version set | Owner explicitly approved exact versions; resolved dependency evidence, compilation, application-context startup, OpenAPI generation and 14 tests passed | Modulith's published matrix remains stale; preserve compatibility checks on upgrades | **APPROVED** |
| Modular monolith and hexagonal architecture | Use one modular deployable with package boundaries and explicit APIs | Owner explicitly approved; Modulith boundary test passes | Future modules need boundary/API reviews | **APPROVED** |
| Tenant and organisation model | Tenant is customer account; organisation belongs to exactly one tenant; tenant may own many | Owner explicitly approved; initial schema uses tenant-scoped organisation FK | None for foundation relationship | **APPROVED** |
| Membership and app permission authority | People DB is authoritative; Keycloak is authentication authority | Owner explicitly approved; `(iss, sub)` mapping and membership query implemented/tested | Keycloak deployment/client facts remain unconfirmed | **APPROVED** |
| Tenant enforcement and database constraints | Tenant-scoped queries, composite FKs, cross-tenant tests from start | Owner explicitly approved; initial constraints/tests pass | Must be repeated for each tenant-owned module/table | **APPROVED** |
| API convention | `/api/v1`, RFC 9457 Problem Details, OpenAPI | Owner explicitly approved; `/v3/api-docs` generation passed | Security 401/403 error representation needs explicit API integration test | **APPROVED** |
| Liquibase execution | Auto for local/test; separate controlled deployment step; forward-only | Owner explicitly approved; migration applied successfully on PostgreSQL 16; changeset test passes | Migration workflow/runbook before deployment | **APPROVED** |
| RLS state | Keep disabled pending all proof gates | Owner explicitly approved; transaction-local setting lifecycle has partial test evidence | RLS policy behavior, least-privilege DB role, exception/cancel/repository-path tests remain | **APPROVED** (disabled direction); **REQUIRES TECHNICAL PROOF** (enablement) |
| JWT validation vs Keycloak configuration | Implement People-side configurable fail-closed JWT validation; do not modify realm, clients or auth flows | Section 4 specifies issuer/JWKS/audience/algorithm/clock-skew inputs and required validation; tests use isolated test keys | Exact trust URLs, audience, token claims, signing/key rotation, client topology and step-up claim remain owner-confirmation values | **APPROVED** (application-side validation); configuration values **REQUIRES CONFIRMATION** |
| Keycloak realm/client | Provisionally use existing `zimesfield` realm and dedicated `zimesfield-people` client; make no changes | Section 4 lists exact ownership, issuer/JWKS/audience, client topology, URI, claim, key rotation and logout facts | Confirm realm ownership/access and each environment value before configuring or enabling deployed trust | **REQUIRES CONFIRMATION** |
| Stateless tenant selector | `X-Tenant-ID` is an untrusted selector; validate membership and current DB permissions on every tenant-scoped request | Owner explicitly approved this model; no server-side selection state; revoked access removed on next request | Implement universal request boundary; test missing/forged selector, route coverage, concurrency, role/membership revocation and CORS | **APPROVED** (design); **REQUIRES TECHNICAL PROOF** before protected APIs |
| Detailed role matrix and field scopes | Use revised matrix as proposal only | Sensitive data, compensation, membership, self-service and owner guards now defined | Owner must approve precise grants; payroll enforcement is separately test-gated | **PROPOSED**; **REQUIRES CONFIRMATION** |
| Payroll separation of duties | Block approval of own compensation changes/individual adjustments; allow batch approval with own unchanged ordinary salary; decide approver/finaliser distinctness in payroll workflow | Item-level actor conflict proposal accounts for ordinary salary entries in batches | No payroll implementation; approve workflow and prove actor/item checks before payroll access | **PROPOSED**; **REQUIRES CONFIRMATION**; **REQUIRES TECHNICAL PROOF** |
| Role grant persistence | Current-state projection plus append-only role grant/revocation audit; DB runtime role cannot update/delete history | Owner explicitly approved append-only history; audit data receives separate table privileges | Test runtime role privilege inheritance and transactional projection/event writes; confirm bootstrap actor handling | **APPROVED** (direction); **REQUIRES TECHNICAL PROOF** (DB privileges/tests) |
| Sensitive/compensation entitlements | Never inherited from tenant owner/admin roles; Phase 1 keeps restricted permission catalogue entries, role mappings and member grants empty with no grant API | Separates tenant administration from employee, compensation, bank/payment and export access | Confirm detailed role matrix and any future exceptional-grant authority before seeding or exposing a grant route | **APPROVED** (no implicit/seeded privileged grants); future grant policy **REQUIRES CONFIRMATION** |
| Configurable second-owner approval | Step-up and audit always required; second active owner approval policy centrally configurable, recommended default on; last-owner protection invariant | Owner requested configurable policy; last-owner safety remains unconditional | Integrate step-up evidence with confirmed Keycloak claims; test policy on/off and cannot be changed by tenant admin | **APPROVED** (policy direction); **REQUIRES TECHNICAL PROOF** (enforcement) |
| `updated_at` and actor attribution | Database trigger sets `statement_timestamp()`; application sets actor from validated identity | Owner explicitly approved database-maintained time and app-supplied actor, subject to tests | Test multi-row updates, timezone independence and actor attribution; bootstrap actor/tenant provisioning remain open | **APPROVED** (direction); **REQUIRES TECHNICAL PROOF** (tests); bootstrap **REQUIRES CONFIRMATION** |
| ULID storage | Preserve existing 001's uppercase `varchar(26)` baseline; do not claim platform compatibility until verified | 001 specifies `varchar(26)` and uppercase ULID checks; Profilenest uses Java `String` and `Ulid.from(String)`, but persisted platform SQL type/collation was not found | Platform owner to confirm generator/version, persisted type/case/collation and representative IDs; test round-trip. If incompatible, propose only a forward migration | **REQUIRES CONFIRMATION**; storage compatibility **REQUIRES TECHNICAL PROOF** |
| Permission schema and resolver | Implement catalogue/mapping/grant schema and deny-by-default resolution; leave unapproved privileged permission rows/mappings/grants empty; no privileged route or grant API | Section 12 defines explicit role mapping and separate restricted grants; DB is authoritative | Prove empty default seed, deny behavior and runtime DB privileges; approve Section 5 before any permission data is seeded | **APPROVED** (schema/resolver direction); **REQUIRES TECHNICAL PROOF**; matrix **REQUIRES CONFIRMATION** |
| Exceptional permission policy | Separate scoped current projection plus append-only grant/revoke history; independent approver and expiry are required for any future grant | Separates current authorization state from immutable grant/revoke audit | Authority, scope, expiry and notification policy must be approved before any grant or endpoint | **PROPOSED**; **REQUIRES CONFIRMATION** |
| Dependency vulnerability policy | OWASP Dependency-Check Maven 13.0.0; fail on CVSS >=7.0 or known-exploited; critical no risk waiver, high exceptions tightly bounded | Official plugin supports CVSS build threshold and fail-on-error; official v13.0.0 release verified | Implement scanner and exception/report workflow; license allow/deny policy remains separate confirmation | **PROPOSED for approval**; implementation acceptance proof required |
| Secure bootstrap owner | Operator-controlled, non-public, dual-approved provisioning; pending owner invitation bound to authenticated `(iss,sub)` | No first-user claim; hashed, expiring, single-use invitation and atomic audited activation prevent unauthorised owner claim | Confirm operator identities/evidence source/step-up attestation and expiry period before operational use | **PROPOSED**; **REQUIRES CONFIRMATION** for operational policy; **REQUIRES TECHNICAL PROOF** |
| Immutable migration 001 | Never edit 001; all changes use new forward changesets; CI hashes and compares the baseline | Observed SHA-256 `9cb14f339b23f669c3847290d66f821a6b7983dc366d62bedcff780d2ab3d16f`; Liquibase checksum mismatch is also a guard | File is currently untracked in this workspace; first authorized implementation must commit unchanged bytes and checksum manifest; require migration-owner review | **APPROVED**; **REQUIRES TECHNICAL PROOF** |
| Production migration operation | Liquibase disabled at app startup; separately reviewed migration-only operation runs before rollout | App runtime credentials lack DDL; migration operation has explicit changeset/SQL review and separate identity | No production operation or deployment in Phase 1; demonstrate production profile cannot auto-migrate | **APPROVED**; **REQUIRES TECHNICAL PROOF** |
| Retention, legal hold, purge, backup expiry | No periods or purge behavior or implementation in Phase 1 | Qualified legal/operational review required for each category | Approve category-specific rules before production | **DEFERRED** |

Retention decisions are required before production for employee personal/employment records; contracts and attachments; payroll and tax records; attendance/time records; leave records; compensation history; audit trail; Keycloak and application authentication logs; uploaded documents; exports/reports; backups, replicas and disaster-recovery copies. This report assigns no retention periods and makes no statutory claim.

## 12. Final Phase 1 implementation scope (awaiting explicit approval)

This section is the complete bounded implementation proposal. **No application implementation starts until the project owner explicitly approves this exact scope.** Approval of the architecture does not resolve the confirmation gates below. This report update changes documentation only.

### 12.1 Approved baseline

- Modular monolith; Spring Modulith boundaries; hexagonal architecture and explicit module APIs.
- Java 21; Spring Boot 4.1.3; Spring Modulith 2.1.3; Springdoc 3.2.1; Maven; WebFlux; R2DBC; PostgreSQL 16+; Liquibase.
- Tenant is the customer account; organisation/legal entity belongs to exactly one tenant.
- People database is authoritative for active memberships, assigned roles and effective permissions. Keycloak is the authentication authority, subject to outstanding deployment facts.
- `X-Tenant-ID` is a request selector only. Resolve active membership and current permissions from People storage on every tenant-scoped request.
- Tenant-scoped queries, tenant-inclusive foreign keys/unique constraints, and cross-tenant integration tests are mandatory from the first tenant-owned data.
- UTC `timestamptz` / Java `Instant`; DB-maintained `updated_at`; actor attribution supplied by the application.
- Current role projection plus append-only role-grant/revocation history; normal runtime role cannot update/delete audit history.
- `/api/v1`, RFC 9457 Problem Details, OpenAPI; local/test Liquibase startup; separately controlled, forward-only deployed migrations.
- Keep PostgreSQL RLS disabled until every documented technical proof gate passes and the owner separately approves activation.

### 12.2 Package and module structure

```text
backend/src/main/java/com/zimesfield/people/
├── ZimesfieldPeopleApplication.java
├── identity/
│   ├── api/                 # Authenticated identity contract (issuer, subject)
│   ├── application/         # Token-to-People-identity use cases
│   ├── domain/              # Framework-free identity types/rules
│   └── adapter/{in,out}/    # Reactive JWT security; identity persistence ports/adapters
├── tenancy/
│   ├── api/                 # Validated tenant context and module API
│   ├── application/         # Membership/permission resolution; tenant selection
│   ├── domain/              # Membership, role, permission and policy types
│   └── adapter/{in,out}/    # Web selector boundary; R2DBC persistence/session adapter
├── organisation/
│   ├── api/
│   ├── application/
│   ├── domain/
│   └── adapter/{in,out}/    # Legal-entity foundation persistence only
└── shared/
    ├── identifier/          # ULID type/conversion (storage pending confirmation)
    └── adapter/{in,out}/    # Problem Details, transaction configuration
```

Tests mirror modules under `backend/src/test/java/com/zimesfield/people/`, with `architecture/` for Modulith boundary rules. Modules are direct child packages. Repositories remain module-private; cross-module calls use declared APIs/domain events. `organisation` is limited to tenant/legal-entity foundation records and is not an HR feature module.

### 12.3 Maven dependencies and versions

Use the dependency set and resolved versions verified in Section 2; no forced compatibility overrides:

| Maven artifact | Version/scope |
|---|---|
| `spring-boot-starter-parent` | 4.1.3 |
| `spring-boot-starter-webflux` | Boot-managed 4.1.3 |
| `spring-boot-starter-data-r2dbc` | Boot-managed 4.1.3 |
| `r2dbc-postgresql` | Boot-managed 1.1.3.RELEASE |
| `spring-boot-starter-validation` | Boot-managed 4.1.3 |
| `spring-boot-starter-security` | Boot-managed 4.1.3 |
| `spring-boot-starter-oauth2-resource-server` | Boot-managed 4.1.3 |
| `spring-boot-starter-actuator` | Boot-managed 4.1.3 |
| `spring-boot-starter-liquibase` | Boot-managed 4.1.3 |
| `org.postgresql:postgresql` | Boot-managed 42.7.14, runtime migration driver only |
| `springdoc-openapi-starter-webflux-ui` | 3.2.1 |
| `spring-modulith-bom` / `spring-modulith-starter-core` | 2.1.3 |
| `spring-boot-starter-test` | Boot-managed 4.1.3, test scope |
| `spring-boot-starter-data-r2dbc-test` | Boot-managed 4.1.3, test scope |
| `spring-modulith-starter-test` | Modulith-managed 2.1.3, test scope |
| `spring-security-test` | Boot-managed 7.1.3, test scope |
| `testcontainers-postgresql` / `testcontainers-junit-jupiter` | Boot-managed 2.0.5, test scope |
| `maven-enforcer-plugin` | 3.5.0; transitive JPA/Hibernate ban |
| `org.owasp:dependency-check-maven` | 13.0.0 proposed; SCA policy in Section 10; fail at CVSS >= 7.0 and on scanner/data-source errors |
| Maven Wrapper | Maven 3.10.1 distribution; wrapper 3.3.4 |

R2DBC runtime persistence uses no JDBC repositories. JDBC is transitive through Liquibase and the PostgreSQL JDBC driver is present only to run controlled migrations. Jackson 3.1.8 is the Boot/Springdoc JSON stack; Jackson 2.21 annotations occur transitively on the Modulith documentation test path only. Keep the transitive JPA/Hibernate ban in Maven Enforcer. `dependency:tree` must remain part of the review when versions/dependencies change.

### 12.4 Database objects, constraints, indexes and migration plan

The immutable 001 baseline already stores core identifiers as uppercase-pattern-checked `varchar(26)`. Treat that as the existing schema baseline, not as verified platform interoperability. Confirm platform schema/case/collation and round-trip representative IDs before declaring the representation compatible; any incompatibility requires a separately approved forward migration. Use UTC `timestamptz`. Do not add universal soft deletes.

| Table | Minimum fields / responsibility | Constraints and indexes |
|---|---|---|
| `user_identity` | `identity_id`, `issuer`, `subject`, optional email/display name, audit timestamps/actors | PK identity; unique `(issuer, subject)`; existing 001 uppercase ULID check must be tested against platform IDs. Never use email as identity key. |
| `tenant` | `tenant_id`, name, status, audit fields | PK; status check; existing 001 uppercase ULID check must be tested against platform IDs. Customer account, distinct from legal entities. |
| `organisation` | `organisation_id`, `tenant_id`, `business_key`, legal/display name, status, audit fields | Tenant FK; unique `(tenant_id, business_key)` and `(organisation_id, tenant_id)`; status check; existing 001 uppercase ULID check must be tested against platform IDs. |
| `tenant_membership` | `membership_id`, `tenant_id`, `identity_id`, status, audit fields | FKs to tenant/identity; unique `(tenant_id, identity_id)` and `(membership_id, tenant_id)`; status check; existing 001 uppercase ULID check; index `(identity_id, status)` for active membership resolution. |
| `tenant_owner_invitation` | Invitation ID, tenant ID, intended issuer/subject, hashed one-time verifier, expiry/status, requester/approver operator identities and request reference | Unique token hash; tenant FK; index `(tenant_id, status, expires_at)`; no raw token; exact `(iss,sub)` binding is required to redeem. |
| `tenant_bootstrap_audit` | Append-only request, approval, invitation, redemption and failure events | Tenant/event, operator issuer+subject, intended owner issuer+subject, request reference, UTC time and correlation ID; no cascade or UPDATE/DELETE. |
| `membership_role` | Current effective role projection: `membership_id`, `tenant_id`, role, grant metadata | PK `(membership_id, role)`; composite FK `(membership_id, tenant_id)` to membership; role allow-list; index `(tenant_id, membership_id)` if query plan needs it. Revoke removes projection row. |
| `permission_catalog` | Permission code, description, risk class, scope kind, role-assignable flag, active flag | PK stable code; exceptional-only categories include sensitive employee/document, compensation, bank/payment and exports; controlled catalog changes. |
| `role_permission` | Current approved default role-to-permission policy | PK `(role, permission_code)`; FK to catalogue; role allow-list; DB guard and test prevent exceptional-only codes from being mapped. Controlled by reviewed migration, not tenant admins. |
| `membership_permission_grant` | Exceptional current grant: tenant/member, permission, scope, purpose, requester/grantor, independent approver, expiry | Tenant-inclusive FK; unique active scope; requester != approver; finite expiry for restricted data; revoke removes projection and is audited atomically. Table remains empty and runtime-non-writable; no grant endpoint in Phase 1. |
| `membership_permission_audit` | Immutable exceptional grant/revoke/expiry events | Event ID, tenant/member, permission/scope, action, actor/approver, reason code, UTC event time and correlation ID; no cascade; runtime read-only until an approved grant workflow exists. |
| `membership_role_audit` | Immutable grant/revoke event, tenant, membership, role, actor, event time, request/correlation ID | Append-only event ID; index `(tenant_id, membership_id, occurred_at)`; FK strategy must not cascade-delete history. Runtime role SELECT/INSERT only. |
| `membership_audit` | Immutable membership status transition events | Tenant/member/time lookup index; no UPDATE/DELETE to normal runtime role; preserve actor and reason metadata without secrets. |

Every relationship between tenant-owned records uses tenant-inclusive FKs where applicable. Role/audit data must not be deletable through cascades. Add query indexes based on the documented access patterns above; validate with PostgreSQL integration tests rather than speculative extra indexes. Enforce status and role allow-lists with DB checks. Add no RLS policies in Phase 1.

**Immutable baseline:** never edit or renumber `001-tenant-identity-foundation`; every new table, index, constraint, trigger, seed or privilege change goes in a new forward-only changeset (`002` onward). Current file: `backend/src/main/resources/db/changelog/changes/001-tenant-identity-foundation.yaml`. Its observed SHA-256 is `9cb14f339b23f669c3847290d66f821a6b7983dc366d62bedcff780d2ab3d16f`. It is tracked in the base branch and protected by the checksum manifest and CI verifier. Keep its bytes unchanged; all schema evolution uses new changesets.

**Required change-detection procedure:** add a committed checksum manifest for 001 and a CI verifier that computes SHA-256 and fails on mismatch; after the file is on the base branch, also compare its contents with the PR base (`git diff --exit-code "$BASE_SHA" "$HEAD_SHA" -- backend/src/main/resources/db/changelog/changes/001-tenant-identity-foundation.yaml`). Require database-owner review for migration/checksum-manifest paths. A PostgreSQL integration fixture must apply 001, verify it appears in `DATABASECHANGELOG`, and prove a modified fixture copy produces a checksum mismatch; never run `clearCheckSums` to bypass it. CI also runs `liquibase validate` and a clean forward migration. No test fixture edits or rewrites the actual 001 file.

The 001 checksum also documents the currently encoded ULID representation (`varchar(26)` plus uppercase-pattern checks); it is not evidence of interoperability, which remains gated by Section 7. Add permission catalogue/projection/audit and role audit objects in new changesets only. The catalogue/resolver schema may be added, but do not insert or grant permissions whose matrix is unapproved; in particular, sensitive employee, compensation, bank/payment and export permissions get no catalogue seed, role mapping or membership grant until approved. Keep `role_permission` and exceptional-grant tables empty by default. Local/test profiles may migrate on startup. Production-capable profiles disable Liquibase startup execution, use application runtime credentials without DDL rights, and require a separate reviewed migration operation before rollout. That operation is performed by an authorized migration operator using a migration-only identity and an explicitly reviewed changeset/SQL preview; it is not an application-startup side effect. CI validates the changelog and migrates a clean PostgreSQL 16 database only.

### 12.5 Identity and tenant-resolution responsibilities

- **Identity adapter:** implement configurable JWT validation using the Section 4 properties for JWKS, exact issuer, audience, algorithm allowlist and bounded clock skew. Require signature, `iss`, `aud`, `exp`, `nbf` and non-empty `sub`; invalid/missing configuration fails closed. Map `(iss, sub)` to `user_identity.identity_id`; email/display name are descriptive only. Realm roles do not grant People permissions. Configuration is application-side only; do not edit Keycloak realm, clients or authentication flows.
- **Keycloak is not configured in this scope:** dedicated `zimesfield-people` client and provisional `zimesfield` realm remain contingent on confirmed owner/deployment, issuer/JWKS, audience mapping, frontend type, redirect/logout URIs and web origins. Do not create or modify them.
- **Tenant list:** `GET /api/v1/me/tenants` returns only active People memberships and current role/permission summary for the authenticated user.
- **Selection endpoint:** `POST /api/v1/session/tenant` validates the requested ID against active membership and returns a display/role summary. It does not create server state or authorize future calls by itself.
- **Bootstrap boundary:** no public tenant-creation or first-owner-claim endpoint exists. A trusted provisioning adapter accepts only a dual-approved operator authorization, creates a pending tenant and invitation, and later redeems it for the exact authenticated owner subject. Runtime user requests cannot invoke this use case; operator trust source and exact credential transport require confirmation before operational use.
- **Every tenant-scoped request:** read `X-Tenant-ID` as an untrusted selector; verify current JWT identity; query active membership and current permission mapping/grants from People DB; reject no/invalid/inactive membership; construct immutable request-scoped context; pass validated tenant context to the application service. No fallback to a JWT tenant claim, prior request, thread-local or unvalidated Reactor context.
- Where browser CORS is enabled, allow `X-Tenant-ID` only for explicitly configured origins; never use wildcard origins with credentialed requests. Exact origins remain part of the Keycloak/frontend confirmation gate.
- Missing/invalid authentication is 401; valid user without an active selected membership is 403. Re-check membership and permission state on each request so revocation applies to subsequent requests. Protected HR business routes are absent in Phase 1.

### 12.6 Permission and role management

- Persist role assignment and effective role-permission mapping in People database. Resolve the union of currently assigned roles and explicit grants on each tenant-scoped request.
- Implement the permission catalogue schema and deny-by-default resolver, but leave `permission_catalog`, `role_permission` and `membership_permission_grant` without rows for unconfirmed privileged rights. Do not seed or grant sensitive employee, restricted-document, compensation, bank/payment, export, payroll-approval/finalisation or other unapproved privileged permissions. No protected business APIs or grant-management API is exposed in Phase 1.
- The Section 5 catalogue is proposed, not approved. Do not expose protected business routes or a grant-management API until each role/permission row and exceptional-grant policy is approved.
- Role mappings must exclude restricted employee data, restricted documents, compensation, bank/payment and every export permission. Owner/admin/HR role status does not imply those permissions. Exceptional-grant schema is included but empty and non-writable by the runtime role. Any future grants require scope, purpose, finite expiry, a distinct approver and append-only grant/revoke audit; authorization checks expiry and revocation on each request.
- Export is independent from read and is never implied. Bank/payment permissions have no role or self-service defaults. Payroll-minimum access, if later approved, is a field allowlist and must not imply general compensation or bank access.
- Self-service records resolve from authenticated identity; clients cannot choose another employee record. Enforce field allowlists and prevent self-change of role, tenant, employment status, compensation or payroll inputs.
- Tenant admins may only administer ordinary roles below their own authority. Owner/admin role assignment requires step-up and audit; second-owner approval is centrally configurable and recommended on by default. Tenant admins cannot relax the policy. Last active owner cannot be removed, disabled or demoted under any setting; prohibit self-grant/escalation.
- Record payroll SoD in the policy only: prohibit approving one’s own compensation change or individual adjustment; do not blanket-block a manager’s unchanged ordinary salary appearing in a batch. Whether the preparer differs from approver and whether approver differs from finaliser must be approved with the future payroll workflow. Do not implement payroll authorization or processing in Phase 1.

### 12.7 Audit history and timestamps

- The current role table is a projection; grant/revoke writes update it and append the corresponding audit event in the same transaction. Membership and exceptional-permission changes receive the same treatment.
- `created_at` is a database `timestamptz` default. A PostgreSQL `BEFORE UPDATE` trigger writes `updated_at = statement_timestamp()` for mutable foundation records. Application commands set `created_by`/`updated_by` from the validated actor in the same transaction; bootstrap/system actor handling requires the stated confirmation.
- Separate migration-owner credentials from the normal application runtime database role. Runtime role has only needed `SELECT`/`INSERT` on append-only audit tables and must lack `UPDATE`/`DELETE`, table ownership, superuser and `BYPASSRLS`. Revoke inherited/public grants. Migration credentials are never application credentials.
- Until exceptional-grant policy is approved, runtime role has no `INSERT`/`UPDATE`/`DELETE` on `membership_permission_grant` or `role_permission`; `permission_catalog` is read-only and contains no unapproved privileged codes. Bootstrap-owner provisioning uses its own restricted operator path and does not grant the ordinary runtime role unrestricted tenant creation.
- Integration tests must run as the restricted runtime role, prove audit insert/read succeed and update/delete fail (including inherited privileges), prove current projection and audit event commit/rollback atomically, and verify timestamp trigger/actor behavior. Superuser/migration-owner tamper resistance is an operational—not SQL privilege—control.

### 12.8 API, test architecture and CI

- API: `/api/v1`; OpenAPI at `/v3/api-docs`; RFC 9457 `application/problem+json`; validation extension consistently uses `errors: [{field, code, detail}]`; security 401/403 handlers use the same error contract. Do not add another version scheme.
- **Unit/domain tests:** framework-free identifier/role/permission policy, membership status rules, self-service field policy, owner/last-owner invariants, policy configuration behavior and permission-combination rules.
- **Reactive/API tests:** identity mapping, invalid JWT/issuer/audience behavior through test decoders, `X-Tenant-ID` missing/forged/malformed selector, current membership/permission revalidation on each request, 401/403/400 Problem Details, validation and OpenAPI contract. Exercise tenant resolution through a test-only tenant-scoped handler or service boundary; do not package that test surface as a production business endpoint.
- **PostgreSQL 16 Testcontainers integration tests:** Liquibase clean install and validation; tenant and organisation constraints; wrong-tenant composite FK attempts; membership/role/permission query scoping; revocation taking effect on next request; timestamp triggers; audit append-only grants under restricted role; ULID round-trip against the confirmed platform representation. Do not add a new ULID case/format constraint until the interoperability gate passes; verify 001's existing constraint against platform samples.
- **R2DBC/RLS proof tests:** transaction-local `set_config`, single-connection pool alternating tenants, concurrent request context isolation, rollback, exception/cancellation and connection reuse; keep RLS disabled and assert no RLS-enable migration/policy is applied. These tests are not approval to enable RLS.
- **Architecture tests:** Spring Modulith module verification; prevent forbidden cross-module repository access and framework imports in domain types; banned JPA/Hibernate dependencies.
- **CI:** on each PR to `main` and push to `main`, Java 21 `./mvnw --batch-mode --no-transfer-progress verify` with PostgreSQL 16 Testcontainers, the immutable-migration hash check and OWASP Dependency-Check `13.0.0` using the Section 10 severity policy. Keep `actions/checkout@d23441a48e516b6c34aea4fa41551a30e30af803` (v6.1.0) and `actions/setup-java@77dd5b2ce225ea11469928ac317850245a74ae78` (v6.2.0), full SHAs and verified release signatures. CI has no persistent database/infra.

The CI test fixture may create a disposable least-privilege PostgreSQL role inside the Testcontainers database to verify audit privileges; this does not provision a production database role or infrastructure.

### 12.9 Approved decisions and confirmation gates

**APPROVED baseline:** framework versions above; architecture/module style; tenant/organisation separation; People DB membership/permission authority; stateless per-request tenant selector; tenant-scoped constraints and tests; current role projection plus append-only audit; DB-managed timestamp with app actor; API and Liquibase conventions; current CI direction; RLS disabled pending proof.

**REQUIRES CONFIRMATION before affected implementation:**

1. **Keycloak trust facts:** realm owner/operator and version; exact environment issuer and JWKS URLs, TLS/key rotation, audience and mapper, signing algorithm, claim/lifetime/clock-skew contract, step-up assurance claim, client type/owner, allowed flows, redirect/logout/web origins, logout behavior, and confidential-client secret custodian if applicable. People-side configurable JWT validation is in scope; actual environment values must be confirmed before deployed trust is enabled. No Keycloak realm/client/auth-flow changes.
2. **ULID interoperability:** platform owner to provide authoritative database schema/type/collation, generator/library version and representative IDs. Existing 001's uppercase `varchar(26)` is immutable; prove IDs round-trip through this baseline or obtain separate approval for a new forward-only conversion migration.
3. **Permission policy:** approve the Section 5 role matrix and exceptional-grant issuer/approver/scope/expiry/notification rules before inserting permission catalog rows, role mappings, membership grants or exposing protected APIs. Schema and deny-by-default resolver may be implemented with privileged permission/catalog/mapping/grant tables empty.
4. **Bootstrap operations:** approve named operator authority, customer-ownership evidence, independent approval attestation and one-time invitation expiry. No public tenant-claim route is permitted regardless of these values.
5. **Step-up and second-owner policy:** central owner for the configurable second-owner policy and confirmed Keycloak claim semantics. Step-up and audit are mandatory for privileged role changes; last-owner protection is unconditional.
6. **Audit actor/bootstrap system identity:** define null/system actor semantics for non-user migration/bootstrap events; ordinary role/membership events use authenticated actor IDs.
7. **SCA policy:** accept or amend the proposed OWASP Dependency-Check 13.0.0 policy in Section 10. License allow/deny policy and license exceptions remain a separate confirmation.
8. **Payroll workflow:** future decision on preparer/approver and approver/finaliser separation. Payroll and its authorization remain excluded from Phase 1.

**REQUIRES TECHNICAL PROOF:** module-specific criteria in Section 12.11; 001 immutability verifier; fail-closed JWT tests; bootstrap anti-claim tests; no-privilege-seed tests; ULID interoperability; production-profile Liquibase disabled/runtime DDL denial; tenant-context and R2DBC pool isolation. RLS requires its full separate proof checklist in Section 8 and a later explicit approval.

### 12.10 Explicit exclusions

- Payroll modules, data tables, calculations, workflow, statutory/tax rules, batch or individual payroll adjustments, and payroll authorization implementation.
- Employee, leave, attendance, compensation, recruitment, performance, reporting and compliance feature modules; protected HR business APIs; organisation management workflows beyond foundation persistence/API contracts.
- Keycloak realm/client/authentication-flow creation or modification; identity provider deployment changes; secrets, credentials or unconfirmed production issuer/JWKS/audience/URL values. People-side configurable JWT validation is in scope.
- Enabling RLS, adding active tenant RLS policies, production DB role provisioning, deploying PostgreSQL/Keycloak/other infrastructure, or production deployment.
- Executing production migrations or rollout. The design and runbook requirements for a separate reviewed migration operation are in scope; an actual production migration remains outside Phase 1.
- Retention, purge, legal hold, backup-expiry rules, statutory periods, and production data handling.
- Changing the existing 001 ULID storage representation. Interoperability verification is in scope; any conversion requires a separately approved forward-only migration.

### 12.11 Measurable acceptance criteria for Phase 1 completion

Phase 1 is complete only when every in-scope module and security gate below passes. Any external-value gate may block deployment/configuration, but must not be bypassed with permissive defaults.

1. **Build/framework:** on Java 21, `./mvnw --batch-mode --no-transfer-progress verify` passes with zero failed, errored, or skipped required tests. The resolved tree matches the approved versions and contains no JPA/Hibernate or JDBC repositories.
2. **Identity module:** unit/API tests pass for `(iss,sub)` mapping and uniqueness; valid signature/issuer/audience succeeds; bad signature, issuer, audience, missing `sub`, expired/not-yet-valid token and disallowed algorithm each return 401. Missing deployed issuer/JWKS/audience configuration fails startup; no test/dev decoder or permit-all mode can activate in deployed profiles. No Keycloak request/configuration change is made.
3. **Tenancy/permission module:** PostgreSQL tests prove active membership lookup, inactive/revoked denial, per-request permission resolution, grant/revoke audit transactionality, and immediate denial after revocation. Resolver defaults to deny. Before the matrix is approved, all unapproved privileged catalogue/mapping/grant tables contain zero rows, no sensitive employee, compensation, bank/payment, export or payroll approval/finalisation permission is seeded/granted, no grant endpoint exists, and role membership alone authorizes no protected business operation. A database test proves `role_assignable=false` entries cannot be mapped to roles. Tests also prove second-owner approval can be changed only by central configuration, step-up/audit are required for owner/admin changes, and the last active owner cannot be removed under either policy setting.
4. **Bootstrap-owner use case:** only the operator provisioning boundary can create a pending tenant; there is no public create/claim route. Tests prove dual-operator approval, exact authenticated `(iss,sub)` binding, atomic activation, one-time redemption and audit; unauthenticated claim, wrong subject, replay, expiry, missing approval and concurrent redemption all fail without partial records. `TENANT_OWNER` receives no unapproved permission mapping.
5. **Organisation module:** PostgreSQL tests create multiple organisations under one tenant, reject an organisation whose tenant does not exist, and reject every cross-tenant composite-FK attempt. No HR workflows or protected organisation business API is present.
6. **Shared module:** RFC 9457 error tests cover 400/401/403/404/500 with stable validation extension and no internal detail; timestamps round-trip as UTC `Instant`; identifier tests preserve canonical platform strings. Framework dependencies remain outside domain packages.
7. **Spring Modulith/hexagonal boundaries:** module verification succeeds for identity, tenancy, organisation and shared; architecture tests fail on cross-module repository access, disallowed domain framework imports, or JPA/Hibernate dependency introduction.
8. **Liquibase immutability:** CI verifies the 001 SHA-256 equals `9cb14f339b23f669c3847290d66f821a6b7983dc366d62bedcff780d2ab3d16f`, compares 001 to PR base after it is tracked, and enforces migration-owner review for the migration/checksum manifest. PostgreSQL tests prove Liquibase checksum mismatch is detected for a modified applied changeset. New objects use only new forward changesets; `clearCheckSums` is not used.
9. **Audit/timestamp:** under the restricted runtime DB role, audit SELECT/INSERT succeeds and UPDATE/DELETE fails, including inherited grants. Role projection/audit transactions commit and roll back together. Trigger tests prove every mutable record gets updated `updated_at`, multi-row changes share a statement timestamp, timezone settings do not affect the instant, and `updated_by` is the validated actor.
10. **Tenant isolation/R2DBC:** cross-tenant queries/constraints deny access; selector A/B alternation and concurrency never cross contexts. With a single-connection pool, tenant session propagation is reset after commit, rollback, exception, cancellation and connection reuse. Catalog/schema assertions prove RLS is disabled and no enabling migration/policy exists.
11. **ULID interoperability:** platform owner supplies authoritative persisted type/case/collation and representative IDs; all representative values pass the existing 001 uppercase `varchar(26)` check and round-trip unchanged through People R2DBC/PostgreSQL. If they do not, do not declare Phase 1 complete or change 001; obtain approval for a forward-only conversion migration.
12. **API/OpenAPI:** application context starts in local/test configuration; `/v3/api-docs` is valid and lists only approved `/api/v1` identity/tenant-foundation endpoints. Tenant selection endpoints return 401 for unauthenticated requests and 403 for inactive/non-member selections; no protected HR business API is present.
13. **Production migration safety:** production-capable application profile has Liquibase startup disabled and runtime DB grants contain no DDL. The documented migration operation is a separate, reviewed, operator-run step using migration-only credentials before rollout; CI proves startup does not execute a migration against a pre-migrated database.
14. **CI/SCA:** every PR runs Java 21 Maven verification, PostgreSQL 16 Testcontainers, migration immutability check and Dependency-Check 13.0.0. Findings at CVSS >=7.0 or known exploited block merge except an eligible, unexpired High exception under Section 10; Critical has no risk waiver. Scanner/data failure fails the job. The existing GitHub Actions remain full-SHA pinned and no secret is committed.
15. **Scope exclusions:** repository review confirms no payroll implementation, no employee/leave/attendance/compensation/recruitment/performance/reporting/compliance feature module, no Keycloak realm/client/flow change, no RLS enablement, no infrastructure deployment, no production migration execution, and no retention/purge implementation.

## Scope approval record

**APPROVED by the project owner on 2026-11-28:** Sections 12.2–12.11 are authorized as the exact Phase 1 implementation scope, subject to the exclusions and security conditions recorded there. This authorization includes the inert permission schema/resolver, People-side configurable JWT validation, bootstrap-owner flow with operational activation disabled, immutable-migration verification, and the proposed Dependency-Check policy.

This approval does not configure Keycloak, authorize sensitive permission seeds or grants, waive ULID interoperability proof, enable RLS, execute production migrations, implement payroll or HR feature modules, deploy infrastructure, or define retention rules. The external confirmation gates in Section 12.9 remain in force.
