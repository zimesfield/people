# Controlled database migrations

Application startup does not run Liquibase by default. Local development may opt in with `SPRING_PROFILES_ACTIVE=local`; automated PostgreSQL tests explicitly enable Liquibase.

Deployed environments use the Liquibase Maven plugin as a separate, reviewed operation. The database URL and credentials are supplied only through the environment:

```sh
cd backend
./mvnw --batch-mode liquibase:updateSQL
```

Review the generated SQL and the new forward-only changesets before applying them. The reviewed migration operation is then run explicitly:

```sh
./mvnw --batch-mode liquibase:update
```

Set `PEOPLE_MIGRATION_JDBC_URL`, `PEOPLE_MIGRATION_DB_USERNAME`, and `PEOPLE_MIGRATION_DB_PASSWORD` in the controlled migration environment. These migration-only variables are separate from the runtime `PEOPLE_R2DBC_URL`, `PEOPLE_DB_USERNAME`, and `PEOPLE_DB_PASSWORD` settings. Do not pass production credentials as committed Maven properties, and do not run either command from application startup or the normal pull-request workflow. The `people_app_runtime` database role must be provisioned separately with the approved least-privilege grants before the migration; the schema changeset does not create a login role.

Changeset `001-tenant-identity-foundation` is immutable. Every schema update uses a new forward-only changeset, and CI verifies the approved SHA-256 before the application build.
