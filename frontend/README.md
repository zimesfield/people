# Zimesfield People frontend

F1 provides the Next.js App Router foundation and a fictional, read-only development preview. Production protected routes show an integration-unavailable state. Keycloak, session management, authorized tenant selection and GraphQL are later increments.

## Architecture

- `src/app` owns route composition and server layouts.
- `src/components` owns shared shell, table, form and state components.
- `src/features` owns presentation and typed directory contracts. The directory source is injected into the view.
- `src/i18n` and `messages` own locale configuration and baseline English messages. The approved business timezone is Africa/Lagos.
- `dev` owns fictional identities, tenants, rows and preview routes. The preview launcher copies the app into a disposable project and overlays the preview routes there. Production builds compile only the normal application entry.
- `tests` and `e2e` cover UI contracts and real browser smoke checks.

Use Node 24.23.0 and pnpm 11.29.0. From this directory, run `pnpm install --frozen-lockfile --strict-peer-dependencies`. Run `pnpm dev:preview` and visit http://127.0.0.1:3101/__dev for the fictional preview. `pnpm dev` starts the regular app. The preview tenant selector demonstrates UI state and has no authentication role.

## Verification

Run the following in order. Every command is expected to exit successfully. The audit fails for high or critical findings. The isolation check scans the production artifacts and route manifest. Browser smoke tests exercise both the preview and the production server.

```sh
pnpm install --frozen-lockfile --strict-peer-dependencies
pnpm typecheck
pnpm lint
pnpm format:check
pnpm test:unit
pnpm test:component
pnpm build
pnpm verify:production-isolation
pnpm exec playwright install --with-deps chromium
pnpm test:e2e:smoke
pnpm audit --audit-level high
```

On macOS, use `pnpm exec playwright install chromium` for the matching browser without Linux system packages.

## F2 integration configuration

F2 runs in the Next.js Node runtime. Spring Boot remains responsible for
authentication of API requests, membership validation and business
permissions. The default runtime displays the integration-unavailable state.
Enable integration after verifying the non-production configuration and the
live checklist below. The F1 preview remains available on its isolated route.

| Variable                                                    | Runtime value                                                                                                                              |
| ----------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| `PEOPLE_WEB_INTEGRATION_ENABLED`                            | Set to `true` to enable integration.                                                                                                       |
| `PEOPLE_WEB_ORIGIN`                                         | Canonical HTTPS origin, used for callbacks and origin checks.                                                                              |
| `PEOPLE_OIDC_ISSUER_URL`, `PEOPLE_OIDC_JWKS_URL`            | Confirmed HTTPS issuer and JWKS URL. Discovery must report the configured JWKS.                                                            |
| `PEOPLE_OIDC_CLIENT_ID`, `PEOPLE_OIDC_CLIENT_SECRET`        | Dedicated confidential client with the secret supplied at runtime by its custodian.                                                        |
| `PEOPLE_OIDC_ALLOWED_ALGORITHMS`                            | Comma-separated asymmetric allowlist. The first value is the web client's ID token algorithm.                                              |
| `PEOPLE_API_BASE_URL`, `PEOPLE_API_AUDIENCE`                | Fixed HTTPS backend URL and the confirmed Spring Boot API audience.                                                                        |
| `PEOPLE_REDIS_URL`, `PEOPLE_REDIS_KEY_PREFIX`               | Private `rediss://` connection string, including ACL credentials if applicable, and a session key namespace dedicated to this environment. |
| `PEOPLE_REDIS_CONNECT_TIMEOUT_MS`                           | Connect and command timeout, default 1000 ms.                                                                                              |
| `PEOPLE_SESSION_IDLE_SECONDS`, `PEOPLE_SESSION_MAX_SECONDS` | Server idle and absolute limits, defaults 1800 and 28800 seconds. Align them with Keycloak client settings.                                |
| `PEOPLE_TOKEN_REFRESH_LEEWAY_SECONDS`                       | Refresh window, default 60 seconds. Set below the issued access-token lifetime.                                                            |

Configure Authorization Code with PKCE S256, the exact HTTPS
`/api/auth/callback` URI, and the exact post-logout `/login` URI. Configure the
audience mapper confirmed by the backend operator. Verify that API access
tokens include both `exp` and `nbf`. Confirm the provider's refresh rotation,
revocation, and RP-initiated logout behavior. Redact Cookies, Authorization,
Set-Cookie, OIDC callback query strings and Redis connection strings from
reverse-proxy logs and traces.

Use TLS and an ACL limited to the namespace and GET, SET, DEL, GETDEL and EVAL
as needed by the client and atomic session operations. Redis loss means session
loss and users sign in again. If Redis cannot establish validity, protected
requests fail closed. If failover can roll back token rotation or revive a
logged-out session, the operator must disable integration and switch to a fresh
session namespace before restoring service. There is no automatic failover
reconciliation. Keep preceding namespaces inaccessible after rotation. Confirm
Redis persistence and backups are appropriate for token-bearing sessions.

For local integration tests use `pnpm test:integration` with Docker. It launches
a disposable Redis container on loopback and substitutes identity and backend
HTTP. Follow the standard frontend verification sequence as well. The
container tests do not establish how managed Redis TLS or failover behaves.

### Live non-production checklist

1. Confirm the exact Keycloak issuer, JWKS, web client identity, algorithms,
   People API audience, callback and logout URLs, token lifetimes, and secret
   custodian. Confirm Redis TLS, ACL, recovery guarantees, and network access
   from Next.js to Redis and the backend.
2. With two live non-production tenant memberships, sign in, select tenant A,
   verify both directories and pagination, then switch to tenant B during a
   delayed directory request. Verify cleared UI state, including a second tab,
   and absence of tenant-A records in tenant B.
3. Use a user who lacks membership in tenant B, a user lacking directory
   permission, and a revoked membership. Verify the backend denies access and
   protected records never reach the browser.
4. Exercise concurrent refresh, expiry, logout, and Redis and Keycloak
   unavailability. Validate managed Redis failover or verify issuance of a new
   namespace before traffic is restored. Inspect browser storage, responses,
   build artifacts and redacted logs for token or secret exposure.
