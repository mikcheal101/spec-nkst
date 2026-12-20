# Purpose and Ownership

- Purpose: `church-management-web` is the browser portal for the church management platform. It provides sign-in, security/onboarding gates, role- and permission-gated navigation, and feature pages for dashboard, churches, members, leadership, announcements, contributions, projects, notifications, settings, profile, and search (`src/web/package.json`, `src/web/src/App.tsx`, `src/web/src/components/LayoutNav.tsx`).
- Ownership: No dedicated CODEOWNERS or service owner metadata was found in `src/web` or the inspected root deployment files. `[UNVERIFIED]` Owner/team/on-call.
- Runtime role: The app is a Vite-built React SPA served by Nginx. Nginx also proxies selected `/api/*` paths to backend services (`src/web/Dockerfile`, `src/web/nginx.conf`, `deploy/helm/church-platform/templates/configmap-web-nginx.yaml`).

# Directory Map

| Path | Role | Evidence |
| --- | --- | --- |
| `src/web/package.json` | Package name, Node/npm engines, scripts, dependencies. | `name: church-management-web`, `engines.node 26.14.0`, scripts `dev/build/test/lint/test:e2e*` |
| `src/web/src/` | Application source (entry, routes, pages, components, hooks, services, shared utilities). | `src/web/src/main.tsx`, `src/web/src/App.tsx` |
| `src/web/src/services/api.ts` | Main HTTP client and domain API wrappers. | `request()`, `dashboardApi`, `searchApi`, token refresh logic |
| `src/web/src/shared/api/apiClient.ts` | Secondary generic API client. `[DEAD CODE]` candidate: only test/hook references found; no production page/service import found. | `src/web/src/shared/api/apiClient.ts`, `src/web/src/shared/api/apiClient.test.ts`, `src/web/src/services/api.fallback.test.ts` |
| `src/web/src/context/` | Auth/session bootstrap and token persistence. | `AuthContext.tsx`, `AuthContextSession.ts` |
| `src/web/src/components/` | Layout, guards, global search, tier bootstrap. | `Layout.tsx`, `SecurityGate.tsx`, `TierGate.tsx`, `PermissionRoute.tsx` |
| `src/web/e2e/` | Playwright end-to-end specs. | `src/web/e2e/*.spec.ts`, `src/web/playwright.config.ts` (present), scripts in `package.json` |
| `src/web/scripts/` | E2E auth prep, browser install/check, seed/verify helpers. | `prepare-e2e-auth.mjs`, `playwright-browsers.mjs`, `seed-churches-25.mjs` |
| `src/web/nginx.conf` | Container/runtime reverse proxy and SPA fallback. | upstreams + `/api` routes + `/internal/` deny |
| `src/web/Dockerfile` | Multi-stage build and unprivileged Nginx runtime image. | build stage `node:26.14.0-alpine`, runtime `nginxinc/nginx-unprivileged:1.25-alpine` |
| `src/web/vite.config.ts` | Dev server/proxy and Vitest/coverage config. | port `5173`, proxy rules, coverage thresholds |
| `deploy/helm/church-platform/templates/configmap-web-nginx.yaml` | Helm-rendered Nginx config for web pod. | cluster-local upstreams, API proxy rules |
| `deploy/helm/church-platform/templates/web-deployment.yaml` | Web Deployment. | container port `8080`, probes on `/`, nginx config mount |
| `deploy/helm/church-platform/templates/web-service.yaml` | Web Service. | ClusterIP port `8080` |
| `deploy/helm/church-platform/templates/ingress-web.yaml` | Public web ingress/Gateway route. | host `ingress.webHost`, path `/` |
| `deploy/helm/church-platform/templates/networkpolicy-web.yaml` | Web ingress/egress policy. | ingress from ingress/gateway; egress to auth/api/audit-ledger/DNS/istiod |

# Architecture and Data Flow

```mermaid
flowchart LR
  U[Browser/User] -->|HTTPS :443 web host| ING[Ingress/Gateway\n[UNVERIFIED runtime controller]]
  ING -->|HTTP :8080 /| WEB[Nginx web container\nserves SPA + proxies /api]
  WEB -->|/api/v1/auth,/roles,/me,/users,/audit-logs,/system-configurations,/profile/change-password| AUTH[identity-auth-service :81]
  WEB -->|/api/v1/users/*/church-scopes|conversations and /api/* default| API[identity-api-service :82]
  WEB -->|/api/v1/announcements\nDocker Compose only| ANN[identity-announcement-service :83]
  WEB -->|/internal/* or denied API paths| DENY[404 deny]
  WEB -.->|Helm: /api/v1/announcements returns 503 JSON\n[DRIFT vs Docker Compose nginx]| ANN_MISSING[Announcement not routed in Helm web config]
  U -->|SPA uses fetch + Bearer token\nlocalStorage accessToken/refreshToken| WEB
  WEB -->|5xx/timeout/network failure| RETRY[Client refresh-on-401 queue\nor error response]
```

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser SPA
  participant N as Nginx web edge
  participant A as Auth service
  participant P as API service
  B->>B: User submits login form (Login.tsx)
  B->>N: POST /api/v1/auth/sign-in
  N->>A: proxy /api/v1/auth/*
  A-->>N: 200 {accessToken, refreshToken, securityState}
  N-->>B: 200 auth payload
  B->>B: persistTokens() + parseToken() + AuthContext user set
  B->>N: GET /api/v1/me/permissions (Bearer token)
  N->>A: proxy /api/v1/me/*
  A-->>N: 200 permissions/roles
  N-->>B: 200 permissions
  B->>N: GET /api/v1/dashboard/counters or other /api/* call
  N->>P: proxy /api/* default (or auth-specific route)
  P-->>N: 200 data
  N-->>B: 200 {data,...}
```

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser SPA
  participant N as Nginx web edge
  participant A as Auth service
  B->>N: GET /api/* with expired access token
  N->>A: proxied request
  A-->>N: 401
  N-->>B: 401
  B->>B: request() enters refresh queue (services/api.ts)
  B->>N: POST /api/v1/auth/refresh {refreshToken}
  N->>A: proxy /api/v1/auth/*
  alt Refresh succeeds
    A-->>N: 200 new tokens
    N-->>B: 200 new tokens
    B->>B: store tokens, retry original request once
    B->>N: original request + new Bearer token
    N-->>A: proxied request
    A-->>N: 200 or error
    N-->>B: response
  else Refresh fails / missing token
    A-->>N: non-200 or 429 after retry
    N-->>B: error
    B->>B: clear tokens, toast/redirect to /login
  end
```

# Interfaces and Contracts

## Routes and Guards

- Public routes: `/login`, `/forgot-password`, `/reset-password` (`PublicRoute` redirects authenticated users to dashboard/first-login/onboarding) (`src/web/src/App.tsx:133-141, 175-179`).
- Security-gated routes: `/first-login` (`FirstLoginRoute`), `/onboarding` (`OnboardingRoute`) (`src/web/src/App.tsx:180-181`).
- Protected portal routes: wrapped by `SecurityGate` then `PortalGuard` then `Layout` (`src/web/src/App.tsx:149-170`). Examples: `/dashboard`, `/search`, `/members`, `/churches`, `/pastors`, `/elders`, `/deacons`, `/projects`, `/contributions`, `/announcements`, `/notifications`, `/settings`, `/profile`, `/communicant-approvals`, `/verification-review`.
- Legacy admin routes redirect: `/admins` and `/invite-admin` -> `/dashboard` (`src/web/src/App.tsx:204`).
- Portal role gate: allows only `ELDER`, `ADMIN`, `SUPER_ADMIN`, `PASTOR`, `DEACON`, `CHURCH_ADMIN` (or `hasAuthority` with leadership title evidence). Denial renders inline panel; no redirect and no portal data fetch by layout route (`src/web/src/App.tsx:55-131`).
- Permission gate: `PermissionRoute` enforces AND (`permission`) or OR (`anyPermission`) checks and redirects to `/dashboard` with toast on denial (`src/web/src/shared/components/PermissionRoute.tsx`).
- Security gate: fail-closed for missing/malformed/unsupported `securityState`; redirects to `/login`, `/first-login`, or `/onboarding` based on parsed claims (`src/web/src/components/SecurityGate.tsx`, `src/web/src/shared/utils/securityState.ts`).
- Tier gate: blocks listed tiers; unknown tier (`null`) renders children (backend remains authority) (`src/web/src/components/TierGate.tsx`).

## API Client Contracts (`src/web/src/services/api.ts`)

- Base URL env vars: `VITE_API_BASE_URL`, `VITE_AUTH_API_URL`, `VITE_PROFILE_API_URL`, `VITE_CHURCH_API_URL`, `VITE_PEOPLE_API_URL`, `VITE_CONTRIBUTION_API_URL`, `VITE_ANNOUNCEMENT_API_URL`, `VITE_MEDIA_API_URL`, `VITE_MESSAGING_API_URL`, `VITE_NOTIFICATION_API_URL`, `VITE_DASHBOARD_API_URL`, `VITE_PAYMENT_API_URL`, `VITE_WORKFLOW_API_URL`. Missing values default to `''` (same-origin relative requests).
- `request()` behavior: attaches `Authorization: Bearer <accessToken>` from `localStorage` except refresh endpoint; sets JSON content type unless `FormData`; adds `X-Correlation-ID` when absent; parses JSON/text; normalizes `{data,error,errorMeta}`.
- 401 handling: for non-auth endpoints, attempts one refresh via `POST /api/v1/auth/refresh`; queues concurrent refresh callers; on 429 waits `Retry-After` (capped 120s) then retries once; on refresh failure clears tokens and redirects to `/login` (`refreshAccessToken()`, `request()`).
- 404 status mapping returns `Service not available.`; 401 maps to invalid credentials/permission message depending on context (`request()` status map).
- Domain wrappers include: `dashboardApi.getCounters`, `searchApi.search`, `authApi` (sign-in/out/refresh/permissions/password/profile/onboarding), `userApi`, `churchApi`, `memberApi`, `pastorApi`, `elderApi`, `deaconApi`, `projectApi`, `projectOfferingApi`, `contributionApi`, `contributionDashboardApi`, `roleApi`, `adminApi`, `announcementApi` (`src/web/src/services/api.ts`).
- `[DRIFT]` `src/web/src/shared/api/apiClient.ts` defines another client with different behavior (no refresh queue, no correlation ID, no 401 refresh/retry, no error-meta normalization) and includes `VITE_AUDIT_API_URL` / `API_BASE_URLS.audit`; `services/api.ts` does not define `VITE_AUDIT_API_URL`. Usage appears limited to tests/hooks (`rg` results).

## Auth/Session Contract

- Auth state source: `AuthProvider` (`src/web/src/context/AuthContext.tsx`). Boot reads token from `localStorage` (`readBootState`/`parseToken` in `AuthContextSession.ts`).
- Token storage keys: `accessToken`, `refreshToken` (`AuthContextSession.ts`, `services/api.ts`).
- Session refresh: on boot with refresh token and untrusted/missing access token, provider calls refresh once (`bootRefreshStarted` guard). On 429 during refresh, tokens are kept and sign-out is skipped.
- Logout: clears local session first, navigates to `/login` once, then calls sign-out API best-effort.
- `SecurityGate` requires a valid security state shape (`mustChangePassword`, `onboardingRequired`, `onboardingMissing[]`, `credentialState`, `credentialEpoch`) and fails closed on invalid state (`src/web/src/components/SecurityGate.tsx`).

# Configuration, Secrets, and Feature Flags

## Environment Variables (code-observed)

- API base selection (`import.meta.env`): `VITE_API_BASE_URL`, `VITE_AUTH_API_URL`, `VITE_PROFILE_API_URL`, `VITE_CHURCH_API_URL`, `VITE_PEOPLE_API_URL`, `VITE_CONTRIBUTION_API_URL`, `VITE_ANNOUNCEMENT_API_URL`, `VITE_MEDIA_API_URL`, `VITE_MESSAGING_API_URL`, `VITE_NOTIFICATION_API_URL`, `VITE_DASHBOARD_API_URL`, `VITE_PAYMENT_API_URL`, `VITE_WORKFLOW_API_URL` (`src/web/src/services/api.ts`).
- Additional env vars in secondary client: `VITE_AUDIT_API_URL` (`src/web/src/shared/api/apiClient.ts`). `[DRIFT]` not used by main `services/api.ts`.
- Member tier API base uses `VITE_PEOPLE_API_URL || VITE_API_BASE_URL || ''` (`src/web/src/services/memberTierApi.ts`).

## Config Files

- `src/web/.env.development`: points service-specific `VITE_*` URLs to localhost ports (`81`, `82`, `83`) for Vite dev mode.
- `src/web/.env.e2e.example`: Playwright/E2E endpoint and bootstrap placeholders; explicitly states generated credentials/fixture IDs are written by `prepare:e2e` into gitignored `.env.e2e`.
- `src/web/.npmrc`, `src/web/.nvmrc`: present. `[TODO/GAP]` Contents not inspected in this pass; runtime/tooling constraints beyond `package.json` engines are `[UNVERIFIED]`.
- `src/web/vite.config.ts`: dev server port `5173`; proxies `/api/v1/auth`, `/api/v1/roles`, `/api/v1/announcements`, `/api/` to localhost services and strips `origin`/`referer` headers on proxied requests.

## Secrets and Sensitive Data Handling

- No backend secrets are embedded in web source/Dockerfile. The image builds static assets and serves them with Nginx (`src/web/Dockerfile`).
- Auth tokens are stored in browser `localStorage` (`accessToken`, `refreshToken`) (`src/web/src/context/AuthContextSession.ts`, `src/web/src/services/api.ts`). This is a session-persistence design choice; XSS impact would be high. `[TODO/GAP]` No CSP/HSTS config visible in web app/nginx config here (HSTS is configured at ingress in Helm values/templates).
- Nginx strips inbound `X-Ssl-Client-Verified` and `X-Ssl-Client-CN` at server level, before proxying; every proxied location inherits the clears (`src/web/nginx.conf`, Helm configmap). Good defense against client-supplied identity header spoofing at this hop. A node test (`src/test/nginx-identity-headers.test.ts`) fails if a location overrides headers without the clears.

## Feature Flags / Runtime Toggles

- No `VITE_` feature-flag switches observed in inspected code. Behavior toggles are route/permission/tier/security-state driven (`App.tsx`, `PermissionRoute.tsx`, `SecurityGate.tsx`, `TierGate.tsx`).
- E2E mode is controlled by Playwright scripts/env (`package.json`, `.env.e2e.example`) rather than app runtime feature flags.

# State, Storage, and Migrations

- Client session state: React context (`AuthProvider`) holds `user/loading`; permissions may be refreshed from `/api/v1/me/permissions` (`src/web/src/context/AuthContext.tsx`).
- Persistent browser storage: `localStorage` keys `accessToken`, `refreshToken` (`AuthContextSession.ts`); logout/refresh failure clears them.
- Tier state: in-memory external store (`useSyncExternalStore`) in `src/web/src/hooks/useMemberTier.ts`; no persistent tier store.
- Tier content cache purge: on denied/revoked/narrowed tier, removes restricted React Query keys (`contributions`, `announcements`) and `localStorage` keys prefixed `tier-` plus `tier-content-cache` (`src/web/src/hooks/tierSessionRefresh.ts`).
- Server-state cache: TanStack React Query (`QueryClient` in `src/web/src/main.tsx`, default `retry: 1`, `refetchOnWindowFocus: false`, mutations `retry: 0`).
- Data migrations: none in web app. Web consumes backend APIs; schema migrations are backend concerns. `[UNVERIFIED]` Any IndexedDB/service-worker cache.

# Bells, Whistles, and Hidden Behaviors

- Token refresh queue: concurrent 401 responses share one refresh request (`isRefreshing`, `refreshQueue`) to avoid parallel refresh storms (`src/web/src/services/api.ts`).
- Rate-limit-aware refresh: 429 on refresh waits `Retry-After` (bounded) and retries once (`refreshBackoffMs`, `refreshAccessToken`).
- Session-expiry UX: refresh failure clears tokens and redirects to `/login`; toast shown when a prior token existed (`services/api.ts`, `AuthContext.tsx`).
- Correlation ID: every API request adds `X-Correlation-ID` if missing (`services/api.ts`).
- Vite dev proxy strips `origin` and `referer` headers for proxied API routes (`src/web/vite.config.ts`). This can mask CORS/origin behavior differences from container/Nginx runtime.
- Security gate fails closed for absent/malformed/unsupported security-state claims (`src/web/src/shared/utils/securityState.ts`, `src/web/src/components/SecurityGate.tsx`).
- Portal denial is inline and keeps session active; no automatic redirect (`PortalDenied` in `App.tsx`).
- Global search enforces min length 2, max length 200, debounce (default 250 ms), and keyboard navigation (`src/web/src/components/GlobalSearch.tsx`, `src/web/src/hooks/useGlobalSearch.ts`).
- Tier bootstrap is best-effort: hook errors are swallowed to avoid crashing the tree when QueryClient is missing in bare tests (`src/web/src/components/TierSessionBootstrapper.tsx`).
- `[DRIFT]` Duplicate API client implementations (`src/web/src/services/api.ts` and `src/web/src/shared/api/apiClient.ts`) have different auth/error behavior. This can cause inconsistent security/session handling if the secondary client is used for new code.

# Local Run, Build, and Test

## Prerequisites

- Node `26.14.0` and npm `11.21.3` (`src/web/package.json` engines, `src/web/Dockerfile` uses `node:26.14.0-alpine`).

## Exact Scripts (`src/web/package.json`)

| Command | Purpose |
| --- | --- |
| `npm run dev` | Start Vite dev server on port `3000`. |
| `npm run build` | Type-check (`tsc -b`) then build (`vite build`). |
| `npm run preview` | Preview production build. |
| `npm run test` | Run Vitest once. |
| `npm run test:watch` | Run Vitest in watch mode. |
| `npm run test:ui` | Run Vitest UI. |
| `npm run prepare:e2e` | Prepare E2E auth/fixtures (`node scripts/prepare-e2e-auth.mjs`). |
| `npm run e2e:browsers` | Ensure Playwright browsers (`node scripts/playwright-browsers.mjs ensure`). |
| `npm run e2e:browsers:verify` | Verify Playwright browsers. |
| `npm run e2e:preflight` | Alias to browser ensure. |
| `npm run test:e2e:tooling` | Run Playwright browser-script tests (`node --test scripts/playwright-browsers.test.mjs`). |
| `npm run test:e2e:release-gate` | Preflight + Playwright release-gate specs on chromium/firefox/webkit/edge. |
| `npm run seed:churches:25` | Seed church test data (`node scripts/seed-churches-25.mjs`). |
| `npm run pretest:e2e` | Runs `prepare:e2e` before `test:e2e`. |
| `npm run test:e2e` | Run Playwright tests (default config). |
| `npm run pretest:e2e:e2e` | Runs `prepare:e2e` before `test:e2e:e2e`. |
| `npm run test:e2e:e2e` | Run Playwright tests in `e2e/`. |
| `npm run test:e2e:headed` | Playwright headed mode. |
| `npm run test:e2e:ui` | Playwright UI mode. |
| `npm run test:all` | Run unit tests then E2E (`e2e`). |
| `npm run lint` | ESLint for `src` with zero warnings allowed. |
| `npm run test:e2e:ci` | CI browser gate: `playwright test e2e/church-search-live-sync.spec.ts e2e/church-search-live-sync.accessibility.spec.ts e2e/search-latency.spec.ts --project=chromium --project=firefox --project=webkit --project=edge`. |
| `npm run test:e2e:design:linux` | Run design-system E2E in Playwright Docker image with localhost forwarding. |

## Test/Quality Gates (config-observed)

- Vitest excludes `e2e/**`, `tests/**`, `scripts/**`, `node_modules/**` (`src/web/vite.config.ts`).
- Coverage provider is V8 with global thresholds 95% for statements/branches/functions/lines and per-file thresholds for selected in-scope files (`src/web/vite.config.ts`).
- Some files are explicitly excluded from coverage gate (e.g., `src/main.tsx`, `src/pages/Settings.tsx`, `src/pages/Notifications.tsx`, `src/shared/utils/error.ts`) (`src/web/vite.config.ts`).

# Container and Chart Binding

## Dockerfile (`src/web/Dockerfile`)

- Build stage: `FROM node:26.14.0-alpine AS build`; `WORKDIR /app`; copies `package.json` and `package-lock.json`; runs `npm ci`; copies source; runs `npm run build`.
- Runtime stage: `FROM nginxinc/nginx-unprivileged:1.25-alpine`; copies `/app/dist` to `/usr/share/nginx/html`; copies `nginx.conf` to `/etc/nginx/conf.d/default.conf`.
- Exposed port: `EXPOSE 8080`.
- User: `USER 101` (explicit non-root; aligns with unprivileged base image comment).
- Entrypoint/CMD: `CMD ["nginx", "-g", "daemon off;"]`.
- No build args/env secrets in Dockerfile. Vite `VITE_*` values are compile-time inputs; no runtime injection mechanism is defined here. `[TODO/GAP]` Confirm build pipeline supplies required `VITE_*` values when non-empty bases are needed.

## Nginx Runtime Config (`src/web/nginx.conf`)

- Upstreams (Docker Compose service names): `auth_service -> identity-auth-service:81`, `api_service -> identity-api-service:82`, `announcement_service -> identity-announcement-service:83`. The audit-ledger upstream was removed with the portal route.
- Listens on `8080`, serves SPA via `try_files $uri $uri/ /index.html`.
- Proxies `/api/v1/auth`, `/api/v1/roles`, `/api/v1/me`, `/api/v1/audit-logs`, `/api/v1/system-configurations`, exact `/api/v1/profile/change-password`, and regex `/api/v1/users(/|$)` to auth; proxies `/api/v1/users/*/(church-scopes|conversations)` and default `/api/` to API service; proxies `/api/v1/announcements` to announcement service.
- Denies `/internal/` with `404`.
- Strips `X-Ssl-Client-Verified` and `X-Ssl-Client-CN` at server level (inherited by every proxied location).

## Helm Web Binding

- Nginx ConfigMap: `deploy/helm/church-platform/templates/configmap-web-nginx.yaml` renders same route intent as `nginx.conf` but uses cluster-local service FQDNs and includes correlation header forwarding (`X-Correlation-ID` or configured header). `/api/v1/announcements` returns `503` JSON (not proxied). `/actuator|/internal|/api/v1/internal` denied with 404.
- Deployment: `deploy/helm/church-platform/templates/web-deployment.yaml` runs image from `images.web`, container port `8080`, mounts ConfigMap key `default.conf` at `/etc/nginx/conf.d/default.conf`, probes `GET /` on port `http`, uses config checksum annotations, optional metrics scrape annotations on port `8080` path from values.
- Service: `deploy/helm/church-platform/templates/web-service.yaml` exposes ClusterIP port `8080` to `targetPort: http`.
- Ingress: `deploy/helm/church-platform/templates/ingress-web.yaml` routes `ingress.webHost` path `/` to web service port `8080`; supports Gateway API or Nginx Ingress with TLS/HSTS/redirect settings from values.
- NetworkPolicy: `deploy/helm/church-platform/templates/networkpolicy-web.yaml` allows ingress only from configured ingress namespace/pod labels (and optional Gateway labels) on TCP `8080`; allows egress to DNS, optional Istiod, auth, api-service, and audit-ledger ports.
- Values: `deploy/helm/church-platform/values.yaml` sets web image (`nkst/web` tag `1.0.0`), replicas `2`, resources, probes, PDB enabled; global security context `runAsNonRoot` and container `capabilities.drop: [ALL]`.

## Docker Compose Web Binding (`docker-compose.yaml`)

- `web` service builds `src/web/Dockerfile`, container name `church-web`, maps `3000:8080`, joins `church-network`.
- Depends on healthy `auth`, `api-service`, `announcement`, `audit-ledger-service`.
- No `VITE_*` build args or environment variables are passed to the web build/runtime. Runtime Nginx serves static files and proxies to compose service names.

## Config-to-Code / Deployment Drift

- `[DRIFT]` Nginx route coverage differs from Vite dev proxy: `nginx.conf`/Helm proxy `/api/v1/me`, `/api/v1/audit-logs`, `/api/v1/system-configurations`, `/api/v1/profile/change-password`, and nested `/api/v1/users/*/(church-scopes|conversations)`; `src/web/vite.config.ts` proxies only `/api/v1/auth`, `/api/v1/roles`, `/api/v1/announcements`, `/api/`. Dev-mode requests for unproxied auth-owned paths may fail or hit wrong backend depending on local setup.
- `[DRIFT]` Announcements routing differs by environment: Docker Compose `nginx.conf` proxies `/api/v1/announcements` to `identity-announcement-service:83` and compose web depends on `announcement`; Helm web config returns `503` for `/api/v1/announcements` and Helm values/workloads do not define a web announcement upstream. Behavior differs between compose and Helm.
- `[DRIFT]` Vite dev server port is `5173` (`vite.config.ts`) but `npm run dev` script forces `--port 3000` (`package.json`). Script and config default are inconsistent.
- `[DRIFT]` Duplicate API clients (`services/api.ts` vs `shared/api/apiClient.ts`) expose different env var sets (`VITE_AUDIT_API_URL` only in secondary client) and different security behavior (refresh/correlation handling only in primary client).
- `[RESOLVED]` Docker Compose web no longer depends on `audit-ledger-service` health, and web Nginx no longer declares the ledger upstream (the portal route was removed).
- `[DRIFT]` Helm deployment sets Prometheus scrape annotations on web pod (`prometheus.io/*` on port 8080) while the rendered Nginx config comments that web tier is not a metrics target and denies `/actuator`/internal paths. `[UNVERIFIED]` Whether `/` or another metrics endpoint is intended for scraping.

# Manager Risk Register

| Severity | Risk | Evidence | Impact |
| --- | --- | --- | --- |
| High | Tokens are stored in `localStorage`, increasing impact of any XSS. | `src/web/src/context/AuthContextSession.ts` (`localStorage` access/refresh token), `src/web/src/services/api.ts` (reads/writes tokens). | Stolen tokens can allow session takeover until expiry/revocation. |
| High | Auth/session behavior can diverge because two API clients exist with different security logic. | `src/web/src/services/api.ts` has refresh queue/correlation/401 handling; `src/web/src/shared/api/apiClient.ts` lacks refresh/correlation and uses raw localStorage token. | Future or existing calls using secondary client may fail to refresh, miss tracing, or mishandle auth errors. |
| High | Dev proxy route coverage does not match runtime Nginx/Helm routes for auth-owned endpoints. | `src/web/vite.config.ts` proxies only auth/roles/announcements/api; `src/web/nginx.conf` and Helm configmap also route `/api/v1/me`, `/api/v1/audit-logs`, `/api/v1/system-configurations`, `/api/v1/profile/change-password`, nested users routes. | Local dev can produce false negatives/positives and hide integration defects before containerized testing. |
| Medium | Announcement behavior differs between Docker Compose and Helm. | Compose `nginx.conf` proxies `/api/v1/announcements` to announcement service and web depends on it; Helm config returns 503 for announcements. | Environment-specific feature availability and incident debugging confusion. |
| Medium | Web image build has no explicit `VITE_*` build-arg/env contract. | `src/web/Dockerfile` copies source and runs `npm run build` with no ARG/ENV for `VITE_*`; `src/web/src/services/api.ts` defaults to empty strings. | Misconfigured builds may silently call wrong origins or rely on same-origin assumptions. |
| Medium | Potential dead/legacy client (`shared/api/apiClient.ts`) remains in source. | File exists with parallel implementation; production imports not observed by ripgrep. | Maintenance cost and security drift risk. |
| Low | Web depended on audit-ledger health in Compose but exposed no ledger route. | Resolved: the web `depends_on` entry, the ledger upstream, and the portal route were removed together. | None remaining. |
| Low | Observability config may be inconsistent for web scraping. | Helm deployment adds Prometheus scrape annotations; web Nginx denies actuator/internal and serves SPA. | Metrics scrape noise or missing metrics. `[UNVERIFIED]` |