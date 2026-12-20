# Church Management System

Church management system branded for **Church Management System Church**.

## Structure

- `src/api/` — backend services (auth, api-service, announcement) and infrastructure compose definitions
- `src/web/` — web application
- `src/mobile/` — mobile application (Expo/React Native)

## Local development

- API stack: `docker compose up -d` — runs with the production rate-limit budgets
  (120 requests/min general, 600/min for search). The E2E suite uses a merge file to raise
  them; see [E2E credentials](#e2e-credentials).
- Web: `cd src/web && npm install && npm run dev`
- Mobile: `cd src/mobile && npm install && npm run start`
- Full stack on local Kubernetes: [Local dev on Kubernetes (minikube)](#local-dev-on-kubernetes-minikube).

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
docker compose -f docker-compose.yaml -f docker-compose.e2e.yaml up -d
cd src/web
npm install
npm run prepare:e2e
npm run test:all
```

`docker-compose.e2e.yaml` only raises the rate-limit budgets (1200/min general and search,
announcement 1200/min) because the whole E2E matrix runs as one shared principal. Never merge
it for a real deployment: plain `docker compose up -d` keeps the production defaults
(120/min general, 600/min search).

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

The platform ships as one Helm release in `deploy/helm/church-platform/`. Helm is the
only supported deployment entry point; `kubectl` is for inspecting the result. The full
runbook — prerequisites, secret-manager wiring, TLS/mTLS, backup and restore, and the
promotion gate — is in [`docs/deployment/kubernetes.md`](docs/deployment/kubernetes.md).

### Pick an environment

| Where you want to run | Values files | Namespace | Cluster needs |
|---|---|---|---|
| **Local workstation** (minikube/kind/Docker Desktop) | `values-dev.yaml` + `values-local.yaml` | `church-platform-dev` | Docker + minikube. No ingress, cert-manager, External Secrets Operator, Istio, or Prometheus Operator. |
| **Shared dev cluster** | `values-dev.yaml` | `church-platform-dev` | Ingress controller, cert-manager, External Secrets Operator, Istio, Prometheus Operator. |
| **Staging** | `values-staging.yaml` | `church-platform-staging` | Everything for dev, plus an off-cluster backup bucket and restore-drill target. |
| **Production** | `values-production.yaml` | `church-platform` | Everything for staging, real digest-pinned images, and the promotion/evidence gate. |

`values-dev.yaml` is the **shared dev cluster** profile: it still expects the platform
add-ons and an External Secrets Operator store. A laptop normally has none of those, so
always layer `values-local.yaml` on top of it for local runs.

### First-install bootstrap credential

The first start against an empty auth database seeds exactly one account, `super-admin`.
There is no fixed default password. Two supported ways to obtain the first credential:

**Option A — operator-supplied (recommended for shared servers).** Put a strong password in
the secret store and point the chart at it before the first install:

```yaml
# values-<env>.yaml
secrets:
  refs:
    seedInitialPassword: church/auth/seed-initial-password
```

The ExternalSecret syncs it to the auth Secret as `AUTH_SEED_INITIAL_PASSWORD`, and the
seeder uses it only when the root credential is missing. The account still starts with
`mustChangePassword=true` and `profileRequired=true`, so the first sign-in forces a rotation.
The password must satisfy the composition policy (12+ characters, upper, lower, digit and
symbol, and it must not contain the username); otherwise the auth pod fails fast with the
rule names and never logs the value. Nothing is written to disk in this mode. Once you have
signed in and rotated the password, remove the secret value and the
`secrets.refs.seedInitialPassword` entry.

**Option B — generated one-time password.** With no operator-supplied value the seeder
generates a policy-compliant password, writes the plaintext to
`/app/seed-output/super-admin-temporary-password.txt` inside the auth container, and logs
only the path. Read it once, as soon as the auth pod is Ready:

```bash
kubectl -n <namespace> exec deploy/church-platform-auth -- \
  cat /app/seed-output/super-admin-temporary-password.txt
```

The chart mounts that directory as an `emptyDir`, so the plaintext does **not** survive an
auth pod restart. If the pod is replaced before you read it, the bcrypt hash in the
database is the only remaining copy and the credential cannot be recovered from the pod.

If the generated credential is lost on a local/dev install, reissue it as described in the
minikube step 7 recovery block. In staging or production, prefer resetting it through an
existing super-admin (`POST /api/v1/users/{userId}/credential/reset`) rather than editing
the database. Never set a fixed default password in the chart.

Before any install, render what will be applied:

```bash
# Lint and render the dev/staging/production contracts together.
deploy/scripts/validate-helm-render.sh

# Render the local profile on top of dev and inspect it.
helm template church-platform deploy/helm/church-platform \
  --namespace church-platform-dev \
  --values deploy/helm/church-platform/values-dev.yaml \
  --values deploy/helm/church-platform/values-local.yaml > /tmp/church-local.yaml
```

### Local dev on Kubernetes (minikube)

This is the laptop path. It runs the real chart with the platform integrations switched
off, so you do not need ingress, cert-manager, Istio, or External Secrets Operator.

#### 1. Start a local cluster

```bash
minikube start --cpus=4 --memory=8g
kubectl config use-context minikube
kubectl get nodes
```

Kubernetes 1.29+ is required by the chart. If you use `kind` or Docker Desktop Kubernetes
instead, the rest of the steps are the same except for loading images (see step 3).

#### 2. Build the three application images

```bash
docker compose build auth api-service web
docker images | grep church-management
```

You should see `church-management-auth`, `church-management-api-service`, and
`church-management-web`. The local values file points at those names with the `latest` tag.

#### 3. Load the images into the cluster

minikube does not share your host Docker image store:

```bash
minikube image load church-management-web:latest
minikube image load church-management-api-service:latest
minikube image load church-management-auth:latest
```

For `kind`, use `kind load docker-image <image>`. Re-run these commands after every rebuild.

#### 4. Create the local namespace and the dev-named Secrets

The local profile disables External Secrets Operator, so create the Secrets the chart
expects once. These are **local-only** Secrets, not release-owned resources, so `kubectl`
is the correct tool here. Do not copy this into a shared environment.

```bash
export NS=church-platform-dev
kubectl create namespace "$NS" --dry-run=client -o yaml | kubectl apply -f -

export DB_PASSWORD="$(openssl rand -base64 32)"
export DB_ROOT_PASSWORD="$(openssl rand -base64 32)"
export JWT_SECRET="$(openssl rand -base64 48)"
export INTERNAL_AUTH_TOKEN="$(openssl rand -base64 48)"
export AUTH_BACKFILL_LEGACY_ROOT_PASSWORD="$(openssl rand -base64 32)"
export REDIS_PASSWORD="$(openssl rand -base64 32)"
export METRICS_SCRAPE_TOKEN="$(openssl rand -base64 32)"
# Optional: pin the first-login super-admin password instead of reading a generated one from
# the auth pod. Leave empty to use the generated one-time password (see the bootstrap section
# above). Any value you set must satisfy the password policy and is still rotated at sign-in.
export SEED_INITIAL_PASSWORD=""

kubectl -n "$NS" create secret generic church-db-credentials-dev \
  --from-literal=DB_PASSWORD="$DB_PASSWORD" \
  --from-literal=DB_ROOT_PASSWORD="$DB_ROOT_PASSWORD" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl -n "$NS" create secret generic church-auth-secrets-dev \
  --from-literal=JWT_SECRET="$JWT_SECRET" \
  --from-literal=INTERNAL_AUTH_TOKEN="$INTERNAL_AUTH_TOKEN" \
  --from-literal=AUTH_BACKFILL_LEGACY_ROOT_PASSWORD="$AUTH_BACKFILL_LEGACY_ROOT_PASSWORD" \
  --from-literal=AUTH_SEED_INITIAL_PASSWORD="$SEED_INITIAL_PASSWORD" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl -n "$NS" create secret generic church-redis-credentials-dev \
  --from-literal=REDIS_PASSWORD="$REDIS_PASSWORD" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl -n "$NS" create secret generic church-metrics-credentials-dev \
  --from-literal=METRICS_SCRAPE_TOKEN="$METRICS_SCRAPE_TOKEN" \
  --dry-run=client -o yaml | kubectl apply -f -
```

The dev values use the `*-dev` Secret names. If you regenerate these values **after**
MySQL has initialised, the existing MySQL data volume still has the old password and the
apps will fail to connect. In that case delete the namespace (and its PVCs) and start
again.

#### 5. Install the release

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform-dev \
  --values deploy/helm/church-platform/values-dev.yaml \
  --values deploy/helm/church-platform/values-local.yaml \
  --timeout 20m
```

Deliberately no `--atomic`: the release runs migration Jobs, and an automatic rollback could
re-run the previous revision's migration against a partially migrated schema. A failed
release is fixed forward, never rolled back across a migration.

`values-local.yaml` disables ingress, cert-manager, the mesh, NetworkPolicies, the
Prometheus Operator, and backups, and scales every workload to one replica. MySQL, Redis,
and the migration Job still run in-cluster.

#### 6. Wait for the rollout

Check what the release created. Every resource lives in the `church-platform-dev`
namespace, so each `kubectl` command needs `-n church-platform-dev`. A bare
`kubectl get pods` queries the `default` namespace and reports `No resources found` even
though the app is running.

```bash
# Pods, Services, and the Helm release for this app
kubectl -n church-platform-dev get pods
kubectl -n church-platform-dev get svc
helm list -n church-platform-dev

# Everything across all namespaces, if you are unsure where it landed
kubectl get pods -A
```

To stop repeating `-n church-platform-dev`, make it the default for this context:

```bash
kubectl config set-context --current --namespace=church-platform-dev
kubectl get pods        # now lists the app pods
# Undo with: kubectl config set-context --current --namespace=default
```

Then wait for the rollout:

```bash
kubectl -n church-platform-dev get pods
kubectl -n church-platform-dev get jobs -l app.kubernetes.io/component=mysql-migration
kubectl -n church-platform-dev logs -l app.kubernetes.io/component=mysql-migration --tail=100

kubectl -n church-platform-dev rollout status deployment/church-platform-web
kubectl -n church-platform-dev rollout status deployment/church-platform-api-service
kubectl -n church-platform-dev rollout status deployment/church-platform-auth
kubectl -n church-platform-dev rollout status statefulset/church-platform-mysql
kubectl -n church-platform-dev rollout status statefulset/church-platform-redis
```

The migration Job name is revision-scoped, so do not wait on a fixed name. If the API or
auth pods stay in `Init`, the migration Job has not written the current revision marker;
check its logs first.

#### 7. Open the app

```bash
kubectl -n church-platform-dev port-forward svc/church-platform-web 8080:8080
```

The `church-platform-web` Service is `ClusterIP`, so it has no external IP on a laptop
without an ingress; the `port-forward` above is what exposes it. Open
<http://localhost:8080>. The web container proxies `/api` to `auth` and `api-service`, so
this one port-forward is enough. Keep the terminal open while you use the app.

Confirm it is serving from a second terminal:

```bash
curl -I http://localhost:8080/     # expect HTTP/1.1 200
```

The first boot seeds the `super-admin` account. Its first-login credential is either the
`AUTH_SEED_INITIAL_PASSWORD` you set in step 4, or a generated one-time password inside the
auth pod. For the generated path, read it before the auth pod restarts:

```bash
kubectl -n church-platform-dev exec deployment/church-platform-auth -- \
  cat /app/seed-output/super-admin-temporary-password.txt
```

Sign in as `super-admin` with that password; the app then forces a password change and
profile onboarding. The generated file lives in an `emptyDir`, so any rollout that recreates
the auth pod loses it. If that happens, blank the stored hash and restart auth so the seeder
issues a new one (or applies the pinned `AUTH_SEED_INITIAL_PASSWORD`, if you set one):

```bash
kubectl -n church-platform-dev exec church-platform-mysql-0 -- sh -c \
  'mysql -usa -p"$MYSQL_PASSWORD" -D church_auth_db -e "UPDATE users SET password=\"\" WHERE username=\"super-admin\";"'
kubectl -n church-platform-dev rollout restart deployment/church-platform-auth
```

#### 8. Rebuild while developing

`kubectl apply` does not deploy code here. The pods run prebuilt images, so applying YAML
never rebuilds a jar or bundle, and applying rendered chart output also fights Helm's
ownership of the release. Rebuild the image, load it into the cluster, and roll the release
through Helm:

```bash
SERVICE=auth                 # auth | api-service | web
TAG=dev-$(date +%s)

case "$SERVICE" in
  auth)        VALUES_KEY=auth;       DEPLOY=church-platform-auth ;;
  api-service) VALUES_KEY=apiService; DEPLOY=church-platform-api-service ;;
  web)         VALUES_KEY=web;        DEPLOY=church-platform-web ;;
esac

docker compose build "$SERVICE"
docker tag "church-management-$SERVICE:latest" "church-management-$SERVICE:$TAG"
docker save "church-management-$SERVICE:$TAG" -o "/tmp/$SERVICE-$TAG.tar"
# Load the tar rather than the `latest` tag: a reused tag can stay cached in the node and
# the pod keeps running the previous image under imagePullPolicy: IfNotPresent.
minikube image load "/tmp/$SERVICE-$TAG.tar"
rm -f "/tmp/$SERVICE-$TAG.tar"

helm upgrade church-platform deploy/helm/church-platform \
  --namespace church-platform-dev \
  --values deploy/helm/church-platform/values-dev.yaml \
  --values deploy/helm/church-platform/values-local.yaml \
  --set "images.$VALUES_KEY.tag=$TAG" \
  --timeout 10m

kubectl -n church-platform-dev rollout status "deployment/$DEPLOY"
```

Use `helm upgrade` rather than `kubectl set image` or a bare `rollout restart`: the upgrade
runs a new migration Job for any new Liquibase changelog, while a restart silently skips
migrations. A bare `kubectl apply -f` would also desync the Helm release state.

#### 9. Tear down

```bash
helm uninstall church-platform -n church-platform-dev
kubectl delete namespace church-platform-dev   # also deletes the MySQL/Redis PVCs
minikube stop
```

#### Troubleshooting the local run

| Symptom | Likely cause | Fix |
|---|---|---|
| `No resources found` from `kubectl get pods` | You are querying the `default` namespace | Add `-n church-platform-dev`, or run `kubectl get pods -A`. |
| Sign-in returns `403 Forbidden` with an `Origin` header | The browser origin is not in `CORS_ALLOWED_ORIGINS` | The local profile allows `http://127.0.0.1:8080` and `http://localhost:8080`. If you forward a different port, update `config.corsAllowedOrigins` in `values-local.yaml` and upgrade. |
| Sign-in returns `401 Invalid credentials` | Wrong password, or the generated one-time seed password was lost after a rollout | Sign in with the `AUTH_SEED_INITIAL_PASSWORD` you pinned (if any), read the generated file from the auth pod, or reissue it as described in step 7. |
| Auth pod `CrashLoopBackOff` with "bootstrap credential does not satisfy the password policy" | The pinned `AUTH_SEED_INITIAL_PASSWORD` is too weak, misses a character class, or contains the username | Provide a policy-compliant value (12+ chars, upper, lower, digit, symbol), then restart auth. |
| `ErrImageNeverPull` / `ImagePullBackOff` | Image not present in the cluster | Run `minikube image load ...` again and `kubectl rollout restart`. |
| API/auth pods stuck in `Init` | Migration Job failed or is still running | `kubectl -n church-platform-dev logs -l app.kubernetes.io/component=mysql-migration`. |
| `CreateContainerConfigError` | A required Secret or key is missing | Check `kubectl -n church-platform-dev get secret` and the pod's `describe` output. |
| Auth or API `CrashLoopBackOff` | Usually a bad DB/Redis credential or short `JWT_SECRET` | `kubectl -n church-platform-dev logs deployment/church-platform-auth`. |
| Browser cannot reach the app | No ingress in the local profile | Run the `port-forward` in step 7. |
| MySQL rejects the app after a secret change | The existing PVC still has the old password | Delete the namespace and reinstall. |

### Shared dev cluster

Use this when you are deploying to the team's real dev cluster, not your laptop. You only
need `values-dev.yaml`; do **not** apply `values-local.yaml` there.

Before installing, confirm the cluster has the dev dependencies and that an operator can
create the external secret entries listed under `secrets.refs` in `values-dev.yaml`:

```bash
kubectl config use-context <dev-cluster-context>
kubectl get crd externalsecrets.external-secrets.io certificates.cert-manager.io
kubectl get pods -n ingress-nginx
kubectl get pods -n istio-system
```

Publish `web`, `api-service`, and `auth` images to the registry and names the chart
expects, or override them on the command line. Then install:

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform-dev --create-namespace \
  --values deploy/helm/church-platform/values-dev.yaml \
  --timeout 15m
```

Deliberately no `--atomic` (migration Jobs run on every release): a failed release is fixed
forward, never rolled back across a migration.

Typical overrides for a real dev cluster:

```bash
--set images.registry=ghcr.io/<your-org> \
--set images.web.repository=<web-repo> \
--set images.apiService.repository=<api-service-repo> \
--set images.auth.repository=<auth-repo> \
--set images.web.tag=<tag> \
--set images.apiService.tag=<tag> \
--set images.auth.tag=<tag> \
--set ingress.webHost=app.dev.<your-domain> \
--set ingress.apiHost=api.dev.<your-domain>
```

External Secrets Operator must sync every `ExternalSecret` before the workloads can start.
Do not hand-create Kubernetes Secrets in this environment; create the remote entries and
let the operator sync them.

```bash
kubectl -n church-platform-dev get externalsecret
kubectl -n church-platform-dev wait --for=condition=Ready externalsecret --all --timeout=5m
kubectl -n church-platform-dev get pods
```

Open the app at `ingress.webHost` once DNS and the dev certificate resolve. Until then,
use `kubectl -n church-platform-dev port-forward svc/church-platform-web 8080:8080`.

### Staging

Staging mirrors production topology at reduced scale and is the first place to validate a
release. It needs the same platform add-ons as the shared dev cluster, plus an off-cluster
backup bucket and restore-drill database.

```bash
deploy/scripts/smoke-deploy.sh --environment staging --dry-run
deploy/scripts/smoke-deploy.sh --environment staging \
  --namespace church-platform-staging --release church-platform
```

`smoke-deploy.sh` installs with `values-staging.yaml`, waits for the rollouts, and runs the
release smoke checks. For a manual install:

```bash
helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform-staging --create-namespace \
  --values deploy/helm/church-platform/values-staging.yaml \
  --timeout 15m
```

Deliberately no `--atomic`: a failed release stays failed for inspection and is fixed
forward, never rolled back across a migration.

### Production

Production pins immutable image digests. The digests in `values-production.yaml` are
all-zero placeholders and are rejected by the chart/validation gate until you replace them
with the digests of the images that passed the supply-chain checks. Production also requires
external secret entries, the full platform stack, and the approval/evidence gate.

```bash
# Fails if digests are still placeholders or the environment contract is broken.
deploy/scripts/validate-helm-render.sh
deploy/scripts/validate-security.sh --environment production

helm upgrade --install church-platform deploy/helm/church-platform \
  --namespace church-platform --create-namespace \
  --values deploy/helm/church-platform/values-production.yaml \
  --timeout 15m
```

Deliberately no `--atomic`: the chart always renders the MySQL migration Job (and by default
the audit-ledger one). An automatic rollback would re-apply the previous revision's migration
Job against a partially migrated schema and hide the failure. If the release fails, inspect
it with `helm status`/`helm history`, fix the cause, and upgrade again (fix forward).

A production release is not promotable just because Helm succeeded. Run the evidence
collection and verification below before announcing the release.

### Roll back

Rollback does not rebuild images. It is not migration-safe: it recreates the previous
revision's migration Job and can re-run old Liquibase against a schema the failed revision
already changed. If a migration ran, fix forward instead (see
[Kubernetes deployment](docs/deployment/kubernetes.md)).

```bash
helm history church-platform --namespace <namespace>
# Only when the failed revision ran no migration, or it is documented backward compatible:
helm rollback church-platform <previous-revision> \
  --namespace <namespace> --wait --timeout 5m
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
