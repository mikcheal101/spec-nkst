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
