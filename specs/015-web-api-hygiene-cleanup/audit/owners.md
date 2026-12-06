# Module-Owner Roster — C2 Resolution

**Feature**: `015-web-api-hygiene-cleanup` | **Task**: T009 | **Date**: 2026-12-06
**Sources**: `web-inventory.md` (T001), `mobile-inventory.md` (T002), `backend-inventory.md` (T003).
**Style**: ASD-STE100. Active voice. One term names one thing.

## Rule

Each module has exactly one owner. Each owner is a squad role. No person names appear here.
Shared components get single ownership with cross-references, not co-owners.
Verification is not ownership. The verifier checks the work. The owner owns the module.

## Web ownership (`src/web/`)

| Module | Path group | Owner |
|---|---|---|
| W1 | App shell (`App.tsx`, `main.tsx`, `vite-env.d.ts`) | Frontend Web Principal |
| W2 | Layouts and shell components (`components/`) | Web Architect |
| W3 | Pages and routes (`pages/`) | Frontend Web Senior |
| W4 | Shared UI components (`shared/components/`, `shared/ui/`) | UI/UX Senior |
| W5 | Shared platform (`shared/api/`, `shared/hooks/`, `shared/utils/`, `shared/i18n/`, `shared/index.ts`) | Frontend Web Principal |
| W6 | State, data hooks, services (`context/`, `hooks/`, `services/`) | Frontend Web Senior |
| W7 | Theme and styles (`styles/`) | UI/UX Principal |
| W8 | E2E suite (`e2e/`, helpers, snapshots, evidence) | QA Principal |

## Mobile ownership (`src/mobile/`)

| Module | Path group | Owner |
|---|---|---|
| M1 | App entry and platform config (`App.tsx`, `app.json`, `babel.config.js`, `metro.config.js`, `tsconfig.json`, `eslint.config.js`, `package.json`) | Mobile Principal |
| M2 | Screens (`src/screens/`) | Mobile Senior |
| M3 | Hooks and feature flags (`src/hooks/`, `src/featureFlags.ts`) | Mobile Developer |

QA Principal verifies all mobile groups, with UI/UX Senior for landmark, heading, and icon checks. Verification confers no ownership.

## Backend ownership (`src/api/`)

| Module | Service path | Owner |
|---|---|---|
| S1 | `announcement/` | Backend Senior |
| S2 | `api-service/` | Backend Principal |
| S3 | `auth/` | Defensive-Security Reviewer |
| M1 | Shared library `modules/jwt/mikkytrionze-jwt-security-starter/` | Defensive-Security Reviewer |
| M2 | Shared contract `modules/grpc-proto/mikkytrionze-grpc-proto/` | Backend Principal |

## Conflict check

No two inventories claim the same file. Web covers `src/web/`. Mobile covers `src/mobile/`. Backend covers `src/api/`. The sets are disjoint.
Known cross-boundary duplication risks stay with their single owners: S2 `shared.audit.AuditLogController` and the S3 auth audit log remain separate findings under Backend Principal and Defensive-Security Reviewer.
Role names use title case throughout. Source inventories varied in casing (web roles were lowercase). The roster normalizes them. Assignments are unchanged.
