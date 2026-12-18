# Bhaddict frontend

The workspace contains two Next.js apps and shared UI and API packages. Run the Spring Boot backend from the parent directory with `./gradlew.bat bootRun`. Run these commands from this directory using Node 24 or later.

```powershell
npm ci
npm run dev:storefront  # http://localhost:3000
npm run dev:admin       # http://localhost:3001
```

Run the two app commands in separate terminals. Open the storefront at http://localhost:3000/en and admin sign-in at http://localhost:3001/en/sign-in. Use the admin account already provisioned in the backend. On a fresh database, Spring Boot can create the first admin from `BHADDICT_BOOTSTRAP_ADMIN_EMAIL` and `BHADDICT_BOOTSTRAP_ADMIN_PASSWORD` set in the backend process before `bootRun`. Use the email and password you set there.

For local debugging, set `$env:BHADDICT_DEV_API_LOG='1'` in each PowerShell terminal before starting Next.js. Set it to `'0'` or remove it and restart to turn logging off. The terminal prints redacted backend calls, and **Backend errors (development)** shows recent redacted failures on localhost. Production ignores the setting.

The admin server stores order-to-shipment links in `.bhaddict-data` under its working directory. For deployment, set `BHADDICT_SHIPMENT_INDEX_DIR` to a persistent writable directory shared by admin instances.

```powershell
node scripts/generate-api.mjs --refresh
node scripts/generate-api.mjs --check
node --test --test-isolation=none scripts/api-client.test.mjs
```

Set `BHADDICT_API_ORIGIN` in the process environment to override the local default for generation and tests. Generate from the checked-in spec with `node scripts/generate-api.mjs` when the local backend is offline. The generated operation IDs match the spec. The transport returns response headers so server callers can handle guest-order credential rotation.

Run `npm run typecheck` to check both workspaces and the API client and `npm test` for Vitest and Testing Library. See [local Playwright tests](docs/tests-to-run-locally.md) for each browser scenario.

For a deployment, set `BHADDICT_API_ORIGIN` to the Spring Boot URL reachable by Next.js and `BHADDICT_STOREFRONT_ORIGIN` to the public storefront origin. Run `npm ci`, `npm run build`, then launch each app with `npm run start -w @bhaddict/storefront` or `npm run start -w @bhaddict/admin`. Put both apps behind HTTPS with distinct hosts and pass the original host through the proxy for Next.js origin checks. Match any browser origins allowed by Spring Boot to its `AUTH_CORS_ORIGINS` configuration. The storefront sends backend requests from the Next.js server.

[Screen designs](docs/screen-design.md) · [Backend gaps](docs/backend-gaps.md) · [Launch placeholders](docs/replace-before-launch.md)
