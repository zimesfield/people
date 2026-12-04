# ULID interoperability evidence

The People application represents ULIDs as `shared.identifier.Ulid`, whose
constructor accepts the canonical uppercase 26-character Crockford Base32
form. `UlidGenerator` encodes the standard 48-bit millisecond timestamp and
80-bit random component. Persistence adapters bind `Ulid.value()` to PostgreSQL
`varchar(26)` and construct `Ulid` from values read from the database. Phase 2
API IDs are exposed as canonical strings through response DTOs.

Existing schema changesets use `varchar(26)` for identifiers. Changeset 005
continues that representation and intentionally adds no new ULID-format check
constraints. This demonstrates consistency among the inspected Java, API and
People database paths.

This repository does not establish the identifier libraries, database
collations, or serialized representation used by every external service.
Therefore cross-system compatibility is not claimed, and no stricter database
format constraint should be added until the platform owner approves a shared
ULID contract and representative external data has been verified.

| Path | Observed behavior |
| --- | --- |
| Java domain | People, Employment and Organisation use the shared ULID value type. It requires an uppercase string with a leading digit from 0 to 7. |
| Tenancy and identity | Tenant selection and the tenant header validate the existing ULID format. Keycloak identity is the issuer and subject pair. The external subject is opaque and is distinct from the internal People identity ID. |
| API and audit | DTOs serialize IDs as strings. Employment request references are validated as canonical ULIDs. The server-generated request correlation value is a ULID string carried in `X-Request-ID` and the Phase 2 audit rows. |
| PostgreSQL | Existing primary and foreign keys store text. Column width alone does not enforce the Java alphabet, case or leading digit. Direct imports therefore require validation before Java readers reconstruct ULIDs. |
| Other services | The repository has no consumer ID contract or representative external payloads that establish cross-service compatibility. |

Platform owner approval is requested before changing the accepted format,
normalizing historical values, or adding PostgreSQL format constraints.
Representative external payloads and stored data are needed for that decision.
