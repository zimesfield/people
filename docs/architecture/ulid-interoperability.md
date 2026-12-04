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
