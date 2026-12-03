# Church Management System

Church management system branded for **Church Management System Church**.

## Structure

- `src/api/` — backend services (auth, api-service, announcement) and infrastructure compose definitions
- `src/web/` — web application
- `src/mobile/` — mobile application (Expo/React Native)

## Local development

- API stack: `docker compose up -d`
- Web: `cd src/web && npm install && npm run dev`
- Mobile: `cd src/mobile && npm install && npm run start`

### Search, church confirmation, and dashboard counters

- MySQL is authoritative; Elasticsearch is a derived, rebuildable read model. The compose
  stack binds Elasticsearch to `127.0.0.1:9200` only and exposes `ELASTICSEARCH_URL` to
  `api-service`.
- The top-of-page search starts at two non-whitespace characters. It returns grouped
  suggestions and never acts as a silent no-op; a query with no matches shows an explicit
  no-results state.
- Creating a church shows an auto-dismissing toast plus a persistent, scrolled-to
  highlight. The created church stays pinned to page 1 for the current list session and is
  cleared when the user changes the search, filter, sort, or page.
- Dashboard counters refresh after successful in-app mutations, on dashboard navigation,
  and when the window regains focus (no background polling). Counters whose provider is not
  configured or unreachable show an explicit `Unavailable` state, never a fake zero.
- Administrative reindex and rollback procedures are documented in
  `specs/010-church-search-live-sync/quickstart.md` §12.

### Runtime secrets

Credentials and signing keys are never committed. `docker-compose.yaml` requires
`DB_PASSWORD`, `DB_ROOT_PASSWORD` and `JWT_SECRET` from the environment — use a
gitignored `.env` file at the repository root (copy `.env.example`) or inject them
from a secret store. Generate strong values locally, for example with
`openssl rand -base64 48`. The same `JWT_SECRET` is injected into auth, api-service
and announcement so their tokens remain interoperable.

Services read `spring.datasource.password` from `SPRING_DATASOURCE_PASSWORD` and
`jwt.secret` from `JWT_SECRET`; direct IDE launches must set those variables too.
Test resources use a clearly non-production key. The previously committed JWT
signing key is revoked and must be rotated in every deployed environment. When an
existing MySQL volume was initialized with different credentials, either supply
those credentials in `.env` or reinitialize the volume after changing
`DB_PASSWORD` / `DB_ROOT_PASSWORD`.

### Member onboarding and credential hardening

The member onboarding feature adds two service-to-service settings and one rollout switch:

- `INTERNAL_AUTH_TOKEN` — shared ≥32-character token for `/internal/**`; the same value must be
  configured for `auth` and `api-service`, and a blank/missing value fails closed.
- `AUTH_SERVICE_URL` — the URL `api-service` uses to reach `auth` inside the private network.
- `AUTH_BACKFILL_CREDENTIALS_ENABLED` — enables the idempotent rollout backfill that flags accounts
  whose password is still the predictable initial value. Keep it `false` until the release operator
  starts the rollout. `AUTH_BACKFILL_CREDENTIALS_PAGE_SIZE` (default `500`) and
  `AUTH_BACKFILL_LEGACY_ROOT_PASSWORD` (comparison-only, never accepted for sign-in) tune it.

Deployment ordering: apply the `auth` Liquibase migrations `v2/015`, `v2/016`, and `v2/017` in that
order, ship the new `auth` code, then roll `api-service` forward and finally enable the backfill.
Rollback: disable the backfill, roll back code (the schema is additive and backward compatible),
and only if necessary roll back `017` → `016` → `015`, capturing `audit_log` first.

A temporary password is displayed once. If the create/reset response is lost, do not create another
member; as a super-admin use `POST /api/v1/users/{userId}/credential/reset` to mint a new one-time
credential and have the user complete `/first-login` (and `/onboarding` when gated). See
`specs/011-member-onboarding-hardening/quickstart.md` §12 for the full procedure.

The Docker Compose stack is a development/test environment using synthetic credentials. TLS/HTTPS
for the public API and TLS/mTLS for the credential-bearing internal hop are required in the
Kubernetes deployment; see [Kubernetes deployment](#kubernetes-deployment-helm) below and
`docs/deployment/kubernetes.md`.

### E2E credentials

Playwright needs `PROFILE_E2E_USERNAME` and `PROFILE_E2E_PASSWORD`. The preferred
local flow is generated credentials:

```bash
docker compose up -d
cd src/web
npm install
npm run prepare:e2e
npm run test:all
```

`prepare:e2e` loads the gitignored `src/web/.env.e2e` first, then resolves
`E2E_AUTH_API_URL` / `E2E_API_URL` as real environment variables > `.env.e2e`
values > local defaults. It idempotently ensures a deterministic root/parent
church plus two linked assignee members under that parent, writes their ids and
display names to `.env.e2e`, rotates and verifies the generated admin password
**before** granting `SUPER_ADMIN`, and passes a bootstrap step-up token so
repeat grants remain safe. `playwright.config.ts` uses the same parser and
precedence for `PLAYWRIGHT_BASE_URL`. `npm run test:e2e` and
`npm run test:e2e:e2e` invoke the preparation step automatically, so a fresh
checkout does not need a copied secret file.

For a shared or CI-managed environment, inject `PROFILE_E2E_USERNAME` and
`PROFILE_E2E_PASSWORD` as real environment variables/CI secrets instead. Real
environment variables always win, and the preparation step skips provisioning
when both are present.

The first generated user needs a bootstrap identity with governance rights.
Local runs use the non-production canonical seed admin only outside CI. CI must
inject `NKST_E2E_BOOTSTRAP_USERNAME` and `NKST_E2E_BOOTSTRAP_PASSWORD` from a
secret store. Never commit those values; `src/web/.env.e2e.example` is the
committed-safe template.

## Kubernetes deployment (Helm)

The platform ships as one Helm release in `deploy/helm/church-platform/`. The full
runbook — prerequisites, secret-manager wiring, TLS/mTLS, backup and restore, and the
promotion gate — is in [`docs/deployment/kubernetes.md`](docs/deployment/kubernetes.md).

### Render and lint before installing

```bash
# Lint and render every environment (dev/staging/production).
deploy/scripts/validate-helm-render.sh

# Render one environment locally to inspect the manifests.
helm template church-platform deploy/helm/church-platform \
  --namespace church-platform \
  --values deploy/helm/church-platform/values-dev.yaml
```

`validate-helm-render.sh` runs `helm lint`, renders each environment, and enforces the
schema, digest, and production-safety checks.

### Install or upgrade

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform --create-namespace \
  --values deploy/helm/church-platform/values-production.yaml \
  --atomic --timeout 15m

kubectl rollout status deployment/church-platform-web --namespace church-platform
kubectl rollout status deployment/church-platform-api-service --namespace church-platform
kubectl rollout status deployment/church-platform-auth --namespace church-platform
```

Use `values-staging.yaml` or `values-dev.yaml` for those environments. In-cluster MySQL,
Redis, backups, and restore are chart-managed; external secrets come from External Secrets
Operator, so the referenced remote keys must exist before install.

### Roll back

```bash
helm history church-platform --namespace church-platform
helm rollback church-platform <previous-revision> \
  --namespace church-platform --wait --timeout 5m
```

### Verify a release

```bash
# Clean-environment install gate (installs, waits, smokes the release).
deploy/scripts/smoke-deploy.sh --environment staging --namespace church-platform-staging \
  --release church-platform

# Run every owner verifier in promotion mode and build the evidence manifest.
# Set PROMOTION_MANIFEST_KEY to sign the manifest; production requires a signature.
PROMOTION_MANIFEST_KEY=... deploy/scripts/collect-promotion-evidence.sh \
  --environment staging --namespace church-platform-staging --release church-platform

# Verify the signed evidence and write the deployment record.
PROMOTION_MANIFEST_KEY=... deploy/scripts/verify-deployment.sh \
  --environment staging --namespace church-platform-staging --release church-platform
```

`collect-promotion-evidence.sh` aggregates the owner scripts (`verify-secrets.sh`,
`verify-network-tls.sh`, `verify-backup-restore.sh`, `verify-rollout.sh`,
`verify-observability.sh`, `verify-availability-sli.sh`, `verify-redis-recovery.sh`,
`verify-authz-boundaries.sh`) into one `<check>.result` per contract check plus a
hash-bound `manifest.json`. A skipped check fails in promotion mode, and
`verify-deployment.sh` rejects hand-written or unbound results. The 16 required checks and
their evidence contract are defined in
[`specs/012-k8s-deployment/contracts/deployment-verification-contract.md`](specs/012-k8s-deployment/contracts/deployment-verification-contract.md).
Do not `kubectl apply` or `kubectl edit` resources owned by the release; change values and
re-run the release instead.
