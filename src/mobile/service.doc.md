# Mobile service (`src/mobile`)

## Purpose and Ownership
- Purpose: Expo/React Native member mobile client for church-management. The code shows sign-in, forced password rotation, onboarding, verification-status view, announcements feed, and member contributions flows (`App.tsx`, `src/shell/*`, `src/features/*`, `src/navigation/*`).
- Ownership: `[UNVERIFIED]` No `CODEOWNERS`/owner field found in `src/mobile` code/config.
- Runtime identity: package name `church-management-mobile` (`package.json`), Expo slug `church-management-mobile` (`app.json`), version `1.0.0` (`package.json`, `app.json`).
- Platform scope: one shared codebase for iOS and Android (`App.tsx` comment, `app.json` `expo.platforms: ["ios","android"]`).

## Directory Map
- `App.tsx`: thin root composition; exports route constants/type re-exports and mounts providers.
- `app.json`: Expo app config (name/slug/version, iOS/Android identifiers, icon/splash, portrait).
- `package.json`: scripts, dependencies, devDependencies, Node/npm engines, npm override.
- `src/shell/`: shell state, route mapping, session hydration, verification/tier refresh, chrome/views (`useShellState.ts`, `RouteContent.tsx`, `ShellViews.tsx`, `ShellChrome.tsx`, `routes.ts`).
- `src/api/`: API client, origin config/routing, session parsing, global fetch adapter, tier purge (`client.ts`, `config.ts`, `originRouting.ts`, `session.ts`, `globalFetcher.ts`, `tierPurge.ts`, `types.ts`).
- `src/security/`: credential/tier/member guards and keystore (`CredentialStore.ts`, `tierGuard.ts`, `tierGuardRoutes.ts`, `tierSession.ts`, `memberGuard.ts`, `memberSessionGuard.ts`).
- `src/features/`: feature modules (`sign-in`, `rotation`, `onboarding`, `status`, `announcements`, `contributions`, `profile`). Each follows feature folders (`api/`, `components/`, `hooks/`, `validation/` where present).
- `src/navigation/`: member tab config and navigator (`memberTabs.ts`, `MemberNavigator.tsx`, `MemberTabContent.tsx`).
- `src/hooks/`: cross-feature hooks (`useSignOut.ts`, `useTierGuard.ts`, `useRotationGuard.ts`, `useVerificationStatus.ts`).
- `src/components/`: shared UI (`ui/*`, `icons/*`, `PhotoUpload*`, `NoticeBanner.tsx`).
- `src/theme/`: design tokens (`tokens.ts`).
- `src/screens/testSupport/`: test helpers (`layoutAssertions.ts`, onboarding fixtures/support).
- `src/__tests__/`: app/shell/import-boundary tests.
- `e2e/`: Detox E2E specs (`member-core.e2e.js`, `contributions*.e2e.js`, support files). `[UNVERIFIED]` E2E execution not run in this review.
- `android/`, `ios/`: native project directories present.
- `assets/`: icon/splash assets referenced by `app.json`.
- `artifacts/`, `coverage/`, `.expo/`, `node_modules/`: generated/local/runtime artifacts; not source-of-truth logic.

## Architecture and Data Flow

```mermaid
flowchart LR
  U[Mobile user] --> APP[Expo app\nApp.tsx]
  APP --> SHELL[Shell\nuseShellState/RouteContent]
  SHELL --> STORE[SecureStore\nCredentialStore/tierSession]
  SHELL --> CLIENT[ApiClient\nclient.ts]
  CLIENT --> ORIGIN[originForPath\nconfig.ts/originRouting.ts]
  ORIGIN --> AUTH[Auth service /api/v1/auth/*\n:81 in dev derivation]
  ORIGIN --> API[API service /api/v1/*\n:82 in dev derivation]
  ORIGIN --> ANN[Announcement service /api/v1/announcements*\n:83 in dev derivation]

  CLIENT -->|403 ROTATION_REQUIRED| ROT[Rotation route\nforced]
  CLIENT -->|401 UNAUTHENTICATED| EXP[Session-expired branch\nclear session + sign-in required]
  CLIENT -->|network/fetch missing| NET[Network unavailable error\ncaller handles]:::risk
  STORE -->|keystore read/write fail| FAILCLOSED[Fail closed / local clear best effort]:::risk

  classDef risk stroke:#d33,stroke-width:1px;
```
- Notes: origin split is code-driven (`src/api/config.ts`, `src/api/originRouting.ts`). External service availability and gateway topology are `[UNVERIFIED]` beyond code/env derivation rules.
- `[DRIFT]` `README.md` project root documents web/API/Helm flows; no mobile run/build section found in root README. Mobile-specific env/ops documentation is limited to code/comments and Detox specs.

```mermaid
sequenceDiagram
  participant U as User
  participant S as SignInScreen/useSignInForm
  participant C as ApiClient
  participant A as Auth API
  participant K as SecureStore
  participant SH as Shell

  U->>S: Enter username/password and submit
  S->>C: POST /api/v1/auth/first-login (signInClient)
  C->>A: JSON request
  A-->>C: 200 AuthSession (rotationRequired/securityState/tokens)
  C-->>S: session
  S->>SH: onSuccess(session)
  SH->>C: setSession(session)
  SH->>K: saveSession(access/refresh/gate) (best effort)
  alt rotationRequired or PASSWORD missing
    SH-->>U: /rotation (ForcedRotationScreen)
  else onboarding PROFILE missing
    SH-->>U: /onboarding (OnboardingScreen)
  else full session
    SH->>C: GET /api/v1/members/me/tier (refreshTierSession)
    SH->>C: GET /api/v1/members/me/verification/status
    SH-->>U: /status or member tabs (fail-closed until data)
  end
```

```mermaid
sequenceDiagram
  participant U as User
  participant V as Member screen
  participant C as ApiClient
  participant A as Protected API
  participant SH as Shell/useSignOut

  U->>V: Open protected action
  V->>C: request(path)
  alt local session limited and path not allowlisted
    C->>SH: onRotationRequired(/rotation)
    C-->>V: undefined (no network)
    SH-->>U: rotation screen
  else request sent
    C->>A: HTTP with bearer token
    A-->>C: 401 {status:401, code:UNAUTHENTICATED,...}
    C->>SH: onSessionExpired()
    SH->>A: POST /api/v1/auth/sign-out (best effort)
    SH->>SH: clear SecureStore + clear in-memory sessions
    SH-->>U: ExpiredShell (sign-in required, no restricted content)
  end
```
- `[DRIFT]` Diagram labels service names by configured origin split; actual deployment routing is `[UNVERIFIED]` (no mobile deployment manifest in repo).

## Interfaces and Contracts
- Navigation/routes (`src/shell/routes.ts`): `STATUS_ROUTE='/status'`, `ANNOUNCEMENTS_ROUTE='/announcements'`, `SIGN_IN_ROUTE='/sign-in'`, `ONBOARDING_ROUTE='/onboarding'`, `ROTATION_ROUTE='/rotation'` (from `api/client.ts`), `CONTRIBUTIONS_ROUTE='/restricted/contributions'`, `TIER_DENIAL_ROUTE='/tier-denied'`.
- Member tabs (`src/navigation/memberTabs.ts`): fixed order Status, Announcements, Contributions; min touch target `44`.
- API transport (`src/api/client.ts`): `ApiClient.request(path, options)` prefixes path with origin selected by `originForPath`; adds bearer token when session exists and no `Authorization` header is set.
- Auth/session contract handling (`src/api/client.ts`, `src/api/types.ts`, `src/api/session.ts`): recognizes server envelope (`status,error,code,message,path,correlationId,details`) and legacy fallback (`error` as code, `requestId`); treats only `403 ROTATION_REQUIRED` as rotation denial and only `401 UNAUTHENTICATED` as session-expiry denial.
- Rotation gate (`src/api/client.ts`): limited session allows only `/api/v1/auth/first-login/change-password` and `/api/v1/auth/onboarding/status`; other paths redirect to `/rotation` with no network call.
- Gate sync (`src/api/client.ts`): only auth paths (`/api/v1/auth/first-login`, `/api/v1/auth/first-login/change-password`, `/api/v1/auth/onboarding/status`) can update gate fields from success bodies; non-ACTIVE credential state forces `rotationRequired=true`.
- Sign-out (`src/hooks/useSignOut.ts`): `POST /api/v1/auth/sign-out` with `{accessToken,refreshToken}` body, best effort; local clear always attempted.
- Verification status read (`src/shell/useMemberVerificationStatus.ts`): `GET /api/v1/members/me/verification/status`; unknown/malformed maps to `null` (fail closed).
- Tier read (`src/security/tierSession.ts`): `GET /api/v1/members/me/tier`; malformed/denied/gated read fails closed (revoked/no access semantics) and can trigger purge.
- Announcements API (`src/features/announcements/api/announcementsApi.ts`): `GET /api/v1/announcements?churchId=...&page=&size=`. Client also filters visibility with `visibleAnnouncements`/tier guard.
- Contributions API (`src/features/contributions/api/contributionsApi.ts`, `contributionSubmitApi.ts`): category list, contribution submit/status/history/receipt endpoints under `/api/v1/*` (see those files for exact paths/functions). `[UNVERIFIED]` Backend schema parity not validated in this review.
- Onboarding/profile/photo API: handled by feature APIs/hooks (`src/features/onboarding/api/model.ts`, `src/features/profile/api/*`, `src/features/profile/hooks/*`) through shared `ApiClient`. `[UNVERIFIED]` Full endpoint list not exhaustively expanded here.
- Native integrations: `expo-secure-store` (session/tier persistence), `@react-native-community/netinfo` dependency present (`package.json`) but no direct usage found under `src/` by name search `[TODO/GAP]`/possible unused dependency; `expo-status-bar` used in shell chrome.

## Configuration, Secrets, and Feature Flags
- Expo config (`app.json`): iOS bundle `com.anonymous.church-management-mobile`; Android package `com.anonymous.churchmanagementmobile`; adaptive icon/splash assets; no extra Expo plugins/env schema declared.
- Runtime env vars (`src/api/config.ts`): `EXPO_PUBLIC_API_BASE_URL` (default empty string), `EXPO_PUBLIC_AUTH_BASE_URL` (optional override), `EXPO_PUBLIC_ANNOUNCEMENTS_BASE_URL` (optional override). Origin derivation defaults: `:82 -> :81` for auth, `:82 -> :83` or `:81 -> :83` for announcements; fallback to API origin.
- E2E/dev-only env flags in code: `EXPO_PUBLIC_E2E_VERIFICATION_STATUS=verified` gates verification bypasses (`src/hooks/useVerificationStatus.ts`, `src/features/profile/hooks/profileContainerModel.ts`, `src/features/contributions/components/ContributionsSheetView.tsx`). `[DRIFT][RISK]` Flag is compile/runtime env-driven; no production guard found in code. Detox E2E docs/comments show it is used for E2E (`e2e/contributions-giving.e2e.js` comment).
- `.npmrc`: `engine-strict=true` (`.npmrc`).
- Engines (`package.json`): Node `26.14.0`, npm `11.21.3`.
- Secrets: no hardcoded API secrets/tokens found in source scan; auth tokens are runtime values persisted in SecureStore. `[UNVERIFIED]` No secret scanning performed beyond code inspection.
- Feature flags service: none found. Behavior is driven by session/tier/verification state and env vars.

## State, Storage, and Migrations
- In-memory state: React state/hooks in shell and feature hooks; shared `ApiClient` holds current session in memory (`src/api/client.ts`).
- Secure local storage (`src/security/CredentialStore.ts`): `expo-secure-store` key `nkst.member.session.v2` stores `{version:2, accessToken,refreshToken,rotationRequired,credentialState}`. Legacy key `nkst.member.session.v1` is read for migration fallback and deleted by clear.
- Tier snapshot storage (`src/security/tierSession.ts`): key `nkst.tier.v1` (`TIER_SNAPSHOT_KEY`) stores tier snapshot; invalid/missing parse returns null (fail closed).
- Migration behavior:
  - Session v1 -> v2 read path: legacy tokens hydrate as LIMITED (`rotationRequired:true`, `credentialState:'TEMPORARY'`) (`CredentialStore.readSession`/`legacySessionOf`).
  - T186 invariant enforced on save/read/sync: non-`ACTIVE` credential state forces limited rotation.
- Cache purge (`src/api/tierPurge.ts`): restricted cache keys removed on privilege loss (`nkst.tier.announcements.targeted`, `nkst.tier.announcements.communicant`, `nkst.tier.contributions`, legacy `nkst.tier.sermons`).
- Network cache: React Query `QueryClient` created in `App.tsx` (default config). No explicit persistence adapter found. `[UNVERIFIED]` whether React Query cache is persisted elsewhere.

## Bells, Whistles, and Hidden Behaviors
- Fail-closed security posture: unknown verification status maps to null; unknown tier/denied tier refresh clears access; restricted routes render status/denial (`sessionMappings.ts`, `useTierGuard`, `tierGuard.ts`, `RouteContent.tsx`).
- Rotation gate is dual-layer: local pre-request block for limited sessions + server `403 ROTATION_REQUIRED` handling (`ApiClient.request`/`throwForDenial`).
- Session-expiry handling clears keystore and in-memory sessions, then renders expiry shell without restricted nav/content (`useSignOut.ts`, `ShellViews.tsx`).
- Auth-origin split supports local multi-service ports and single-gateway fallback (`config.ts`); request path routing is prefix-based and exact-prefix safe (`originRouting.ts`).
- Auth success persists session best-effort; persistence failure does not block in-memory navigation (`useShellHandlers.persistAuthSession` catches).
- `globalFetcher` rejects with `Error('Network unavailable.')` when global `fetch` is missing; JSON parse errors become `{}` (`globalFetcher.ts`).
- Sign-out/revocation is best-effort and never throws for store/network errors (`useSignOut.ts`).
- Membership/tier guard hides Contributions tab for ineligible principals (`useShellTier.ts`, `MemberNavigator.tsx`) but backend remains authority (comments/code).
- Detox/E2E hooks: visible testIDs across shell/screens; `EXPO_PUBLIC_E2E_VERIFICATION_STATUS` bypass exists (see drift/risk).
- `[DEAD CODE]`/possible unused: `@react-native-community/netinfo` dependency declared (`package.json`) but no direct source usage found in `src/`. `[UNVERIFIED]` may be used transitively/native side.

## Local Run, Build, and Test
- Install: `npm install` in `src/mobile` (implied by lockfile/scripts). `[UNVERIFIED]` no dedicated mobile README.
- Scripts (`package.json`):
  - `npm run start` -> `expo start`
  - `npm run android` -> `expo run:android`
  - `npm run ios` -> `expo run:ios`
  - `npm run web` -> `expo start --web`
  - `npm run lint` -> `eslint . --max-warnings=0`
  - `npm run test` -> `jest`
- Node/npm constraints: Node `26.14.0`, npm `11.21.3` (`package.json` `engines`, `.nvmrc`, `.npmrc` engine-strict).
- E2E (Detox): config in `.detoxrc.js`; specs in `e2e/*.e2e.js`. Commands not in `package.json` scripts `[TODO/GAP]`; run via local Detox CLI/config (`.detoxrc.js`) `[UNVERIFIED]`.
- CI evidence (`.github/workflows/security.yml`): mobile job runs `npm ci`, `npm run lint -- --format json --output-file eslint-report.json`, and `npm audit --audit-level=high --json` (dependency audit). No mobile `npm test`, no mobile build, no Detox run in workflow. `[DRIFT]` local scripts include tests but CI mobile gate currently enforces lint+audit only.

## Container and Chart Binding
- Not containerized as a server; mobile client build artifact. No `src/mobile/Dockerfile`, no mobile image build step, and no Helm chart/templates referencing mobile app found (`rg` search; Helm chart is `deploy/helm/church-platform` for platform services).
- Deployment binding: none in Helm. Mobile is a client that calls platform APIs configured by Expo public env vars (`EXPO_PUBLIC_*`).
- Native build artifacts/config present (`android/`, `ios/`, `app.json`) for local/device builds; no EAS/Fastlane config files found in `src/mobile` (`eas.json`/`fastlane` not present). `[UNVERIFIED]` release signing/distribution process.

## Manager Risk Register

| Severity | Risk | Evidence | Impact | Mitigation / Status |
|---|---|---|---|---|
| High | E2E-only verification bypass can force verified state if env leaks into non-E2E runtime | `src/hooks/useVerificationStatus.ts` (`EXPO_PUBLIC_E2E_VERIFICATION_STATUS==='verified'`), `src/features/profile/hooks/profileContainerModel.ts`, `src/features/contributions/components/ContributionsSheetView.tsx`; E2E comment uses same var (`e2e/contributions-giving.e2e.js`) | Incorrect client-side verification behavior; restricted UX may open incorrectly in affected builds | Gate by build channel/release config; add explicit production assertion; add CI/check for forbidden release env. `[TODO/GAP]` |
| High | Mobile has no CI test/build/Detox gate; only lint+audit run | `package.json` has `test`/platform scripts; `.github/workflows/security.yml` runs mobile lint + npm audit only (`Scan API, web and mobile`, `Web lint... + mobile lint`) | Regressions in runtime flows (auth/tier/rotation/onboarding/contributions) can merge undetected | Add `npm test` (and typecheck/build/E2E smoke as appropriate) to CI. `[TODO/GAP]` |
| Medium | Keystore/session persistence failures are swallowed in some paths; app continues fail-closed but may lose continuity | `src/shell/useShellHandlers.ts` `persistAuthSession().catch(() => undefined)`; `CredentialStore.saveSession/readSession` throw on underlying store errors; `useSessionHydration.ts` catches and keeps anonymous | Users may be forced to re-authenticate; hard to diagnose device-specific storage failures | Add observability/redaction-safe telemetry and user-visible recovery messaging. `[UNVERIFIED]` telemetry |
| Medium | Origin routing depends on env/port derivation conventions; misconfiguration can send auth/announcements to wrong service | `src/api/config.ts` (`EXPO_PUBLIC_*`, `derivePort`), `src/api/originRouting.ts`; shell wires derived defaults (`useShellClients.ts`) | Login/announcements/sign-out calls fail (401/404/network) in misconfigured environments | Document env matrix per environment; add startup diagnostics/health check. `[TODO/GAP]` |
| Medium | No Docker/Helm/release artifact contract for mobile | No `src/mobile/Dockerfile`, no EAS/Fastlane config found, Helm only for platform (`deploy/helm/church-platform`), CI has no mobile build artifact | Release/distribution process is unclear; operational handoff risk | Define mobile release pipeline (EAS/Fastlane/store) and ownership. `[UNVERIFIED]` |
| Low | Possible unused dependency / dependency drift | `@react-native-community/netinfo` in `package.json` but no `src/` usage found by search | Extra supply-chain/build surface | Confirm need; remove or wire usage. `[TODO/GAP]` |
| Low | Generated artifacts present in working tree (`artifacts/`, `coverage/`, `.expo/`) | `src/mobile` directory listing | Noise/confusion; accidental stale evidence use | Keep generated outputs ignored/cleaned; document artifact policy. `[UNVERIFIED]` ignore rules for all artifact dirs |
