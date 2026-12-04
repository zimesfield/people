# Zimesfield People

Zimesfield People is a Nigeria-first HR management system for SMEs with 10–500 employees.

The backend supports tenant membership and selection, role administration, and tenant-scoped person and employment records. The frontend provides a read-only development preview with fictional data. The regular app currently shows an integration-unavailable state on protected routes. Leave, attendance, compensation, payroll, recruitment, performance, reporting, and compliance are part of the product roadmap.

## Repository layout

| Path | Contents |
| --- | --- |
| [backend/](backend/) | Java 21 and Spring Boot modular monolith built with Spring Modulith, WebFlux, and R2DBC. It uses PostgreSQL 16+, Liquibase migrations, and Keycloak authentication. REST APIs are documented with OpenAPI. |
| [frontend/](frontend/) | Next.js App Router application, shared UI components, and the isolated development preview. |
| [docs/architecture/](docs/architecture/) | Architecture and authorization decisions. |
| [docs/operations/](docs/operations/) | Database migration and dependency security procedures. |

## Local development

### Backend

Use Java 21 and the included Maven Wrapper. Start a local PostgreSQL 16+ instance with a database and database user, then configure `PEOPLE_R2DBC_URL`, `PEOPLE_DB_USERNAME`, and `PEOPLE_DB_PASSWORD`. The default database is `zimesfield_people` on `localhost:5432`, with username `people`.

To enable startup migrations against your local database, set `PEOPLE_JDBC_URL` to the JDBC URL for the same database and start the app with the local profile. Follow the migration guide for database role provisioning and the reviewed migration workflow. [Database migrations](docs/operations/database-migrations.md)

```sh
cd backend
SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
```

The health endpoint is `/actuator/health` and the OpenAPI document is at `/v3/api-docs`. To exercise protected APIs, enable Keycloak with `KEYCLOAK_ENABLED=true` and configure `KEYCLOAK_ISSUER_URI`, `KEYCLOAK_JWKS_URI`, and `KEYCLOAK_AUDIENCE`. [API authorization](docs/architecture/phase2-api-authorization.md)

### Frontend preview

Use Node.js 24.23.0 and pnpm 11.29.0.

```sh
cd frontend
pnpm install --frozen-lockfile --strict-peer-dependencies
pnpm dev:preview
```

Open [the fictional preview](http://127.0.0.1:3101/__dev). Use `pnpm dev` to run the regular app. [Frontend setup and verification](frontend/README.md)

## Verification

Run the backend tests with Docker available for the PostgreSQL Testcontainers suite.

```sh
cd backend
./mvnw --batch-mode --no-transfer-progress test
```

Backend CI runs `./mvnw --batch-mode --no-transfer-progress verify` with `NVD_API_KEY` configured for OWASP Dependency-Check. Frontend CI runs type checking, linting, formatting checks, unit and component tests, a production build and isolation check, Chromium smoke tests, and a dependency audit. [Backend CI](.github/workflows/backend-ci.yml), [Frontend CI](.github/workflows/frontend-ci.yml)

## Contributing

Follow the repository engineering instructions for module boundaries, tenant isolation, and forward-only database changes. [Engineering instructions](AGENTS.md)
