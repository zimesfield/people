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
