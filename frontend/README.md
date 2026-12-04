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
