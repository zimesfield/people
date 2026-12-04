# Phase 2 API authorization map

Every route below is under `/api/v1/tenants/`, requires an authenticated JWT
and exactly one `X-Tenant-ID` header. The tenant filter validates that the
authenticated issuer/subject has an active membership in that tenant. Services
then check the listed permission from the validated membership context.

| Endpoint | Permission | Role grants in changeset 005 |
| --- | --- | --- |
| `GET /api/v1/tenants/people` and `GET /people/{personId}` | `employee.read.basic` | `TENANT_OWNER`, `TENANT_ADMIN`, `HR_MANAGER` |
| `POST /api/v1/tenants/people` | `person.create` | `HR_MANAGER` only |
| `GET /api/v1/tenants/employments` and `GET /employments/{employmentId}` | `employee.read.basic` | `TENANT_OWNER`, `TENANT_ADMIN`, `HR_MANAGER` |
| `POST /api/v1/tenants/employments` | `employment.manage` | `TENANT_OWNER`, `TENANT_ADMIN`, `HR_MANAGER` |

No sensitive employee-data permission is granted implicitly by owner or admin
role names. The Phase 1 approval review contains the broader role matrix, but
no separate Phase 2 approval record for this exact endpoint map was found in
the repository; this document records implementation behavior, not additional
product approval.

The session routes use these rules independently of the tenant header:

| Endpoint | Permission | Eligible identities |
| --- | --- | --- |
| `GET /api/v1/me/tenants` | No permission code | Authenticated JWT. Results contain only the caller's active memberships in active tenants. |
| `POST /api/v1/session/tenant` | No permission code | Authenticated JWT with an active membership in the active tenant selected in the body. |

Role grants come from `role_permission`, based on persisted memberships and
persisted role assignments. Direct grants are resolved separately and respect
permission scope, expiry and revocation. JWT role names do not grant People
permissions. There is no HTTP role-administration or owner-bootstrap endpoint.
The OpenAPI and Swagger UI routes and `GET /actuator/health` are public.
`GET /actuator/info` and the actuator discovery route require authentication
and have no tenant permission code under the existing security configuration.

The tenant filter generates an `X-Request-ID` after validating membership. Both
create operations persist that same value with the audit event within the
business transaction. The Phase 2 list routes return arrays ordered by the
persistence queries, with zero-based `page` and `size` from 1 to 100 (default 50).
