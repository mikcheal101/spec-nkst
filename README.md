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
