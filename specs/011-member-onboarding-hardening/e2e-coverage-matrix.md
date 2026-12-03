# E2E Coverage Matrix — `011-member-onboarding-hardening`

**Task**: T145 (traceable E2E coverage evidence, Constitution IV)
**Measured**: 2026-12-03
**Scope**: SC-003–SC-011, SC-013 and FR-057
**Command** (from `src/web`):

```bash
npm run prepare:e2e
npm run seed:churches:25
npx playwright test e2e/church-selector-performance.spec.ts e2e/member-onboarding-hardening.spec.ts
```

**Result**: 76 / 76 passed (19 tests × 4 projects: `chromium`, `firefox`, `webkit`, `edge`).
Reports: `src/web/test-results/junit.xml` (JUnit) and `src/web/playwright-report/index.html` (HTML).
Per-scenario timing artefacts: `src/web/test-results/timing.json` and
`src/web/test-results/church-selector-timing.json`.

## Browser evidence

| Project | Tests | Result |
| --- | --- | --- |
| `chromium` (Desktop Chrome) | 19 | 19 passed |
| `firefox` (Desktop Firefox) | 19 | 19 passed |
| `webkit` (Desktop Safari) | 19 | 19 passed |
| `edge` (Microsoft Edge) | 19 | 19 passed |
| **Total** | **76** | **76 passed, 0 failed, 0 skipped** |

Both spec files run in every configured project; there are no browser-specific skips.
The add-member dialog suite is parameterised over the three required widths
(`desktop-1920x1080`, `tablet-768x1024`, `mobile-375x812`), so SC-003 executes six
scenarios in each of the four browsers (24 browser runs).

## Acceptance-criterion mapping

| Criterion | Requirement | Playwright evidence (`src/web/e2e/…`) | Browser coverage | Pass evidence / supporting assertions |
| --- | --- | --- | --- | --- |
| **SC-003** | 100% of add-member fields and both actions usable at 375/768/1920 with zero overflow/clipping | `member-onboarding-hardening.spec.ts:193` and `:253` (six parameterised cases) | chromium, firefox, webkit, edge | Every viewport asserts `expectNoHorizontalOverflow`, full control reachability, enabled Save/Cancel, focus indicator and axe scans after validation growth; discarding/declining preserves data and restores focus. |
| **SC-004** | ≥95% of creation attempts show a clear outcome within 2 s of the final `POST /api/v1/members` response (200 samples: 40 × success/validation/conflict/authorization/unexpected-error) | `member-onboarding-hardening.spec.ts:647` (`SC-004: collects 200 notification samples`), `:942` (threshold assertion), `:361` (ISSUED reveal), `:402` (PENDING) | chromium, firefox, webkit, edge | The suite collects exactly `TIMING_ATTEMPTS * 5 = 200` samples from real browser events. Latest run: notification p95 **69.73 ms** (threshold ≤ 2000 ms). Success renders one named notification and one-time credential reveal; PENDING never invents a password. |
| **SC-005** | Zero duplicate members from repeated submissions/retries | `member-onboarding-hardening.spec.ts:361`, `:402` (single truthful outcome, no second create claim) | chromium, firefox, webkit, edge | Browser side proves one notification per authoritative response and no plaintext re-display. Server-side idempotency/duplicate protection is proven by `MemberProvisioningTransactionTest`, `MemberEventIdempotencyServiceTest`, `MemberLinkServiceTest`, and `MemberOnboardingContractTest` (T068/T075/T101–T111); the SC-004 loop also drives 200 repeated submissions across outcomes without creating a duplicate identity in the UI. |
| **SC-006** | 100% of temporary/initial credentials denied protected access until rotation | `member-onboarding-hardening.spec.ts:546` (gated direct route), `:426` (rotation then resume), `:467` (expired credential) | chromium, firefox, webkit, edge | Gated direct route never renders member content; the rotation journey proves the gate clears only after a successful change; the expired case keeps the user on the gate with an alert. Backend matrix: `GatedTokenContractTest` (20) and `SecurityStateFilterTest`. |
| **SC-007** | Zero temporary credentials retrievable after single display; zero in logs/responses/errors | `member-onboarding-hardening.spec.ts:361` (reveal once, then gone), `:402` (no invented plaintext), `:467` (non-disclosing expiry message) | chromium, firefox, webkit, edge | The reveal dialog is dismissed and `getByText(password)` has count 0; PENDING/expired/error states never render a secret. Backend: `CredentialLeakageTest` scans responses, error bodies, URLs and captured logs; T133 records `docker compose logs | grep -F '<temporary password>'` → clean. |
| **SC-008** | 100% of generated credentials complete mandatory rotation before the first protected action | `member-onboarding-hardening.spec.ts:426` (rotate → resume protected route), `:498` (onboarding completion after gate) | chromium, firefox, webkit, edge | After rotation the protected route renders and the first-login form is gone; backend rotation audit/expiry covered by `IdentityCredentialsContractTest` and `CredentialLifecycleService` tests. |
| **SC-009** | 100% of seeded super-admins denied administrative capability until password + profile complete | `member-onboarding-hardening.spec.ts:498`, `:546` | chromium, firefox, webkit, edge | Direct `/members` navigation is redirected to `/onboarding`; the profile step is completed and the administrative render then succeeds. Backend: `OnboardingControllerTest`, `SecurityStateFilterTest`, `IdentityCredentialsContractTest`. |
| **SC-010** | Super-admin onboarding < 2 min from first sign-in, including one validation recovery | `member-onboarding-hardening.spec.ts:769` (measurement), `:942` (threshold) | chromium, firefox, webkit, edge | Measured from the gated sign-in response to the first successful administrative render. Latest run: max **880.93 ms** (threshold < 120 000 ms). |
| **SC-011** | Zero regressions in member listing/search/scoping/role behaviour | `church-selector-performance.spec.ts:68` (real stack, 25-church corpus) | chromium, firefox, webkit, edge | Scoped search/paging still selects a church reachable only after paging in ≤ 3 interactions and < 10 s; backend regression suites (`member/`, `auth/`) and `Members.scope.test.tsx` are run under T135/T131. |
| **SC-013** | ≥95% of sign-ins and first-login rotations render the first authorized route within 2 s (40 + 40 samples) | `member-onboarding-hardening.spec.ts:854` (measurement), `:942` (threshold) | chromium, firefox, webkit, edge | Latest run: sign-in p95 **526.91 ms**, rotation p95 **59.92 ms** (threshold ≤ 2000 ms each); 40 samples per scenario. |

## FR-057 accessibility surfaces

All scans use `@axe-core/playwright` and run in every project.

| Surface | Playwright evidence | Additional assertions |
| --- | --- | --- |
| Closed/open church selector, results, empty, error | `member-onboarding-hardening.spec.ts:284` | Combobox label, listbox/option roles, live-region announcements, focus visibility, keyboard navigation, empty/error copy. |
| Initial selector loading state | `member-onboarding-hardening.spec.ts:322` | Loading announcement and axe scan before any page is cached. |
| Add-member dialog (all three widths, including validation growth) | `member-onboarding-hardening.spec.ts:193` | Dialog name/description, Tab/Shift+Tab containment, Escape close, focus return to the invoking control, `expectEveryControlHasFocusIndicator`. |
| Discard confirmation | `member-onboarding-hardening.spec.ts:253` | Confirmation is a labelled modal, focus stays in the top layer, declining preserves values. |
| Credential reveal | `member-onboarding-hardening.spec.ts:361` | Accessible dialog name, one-time text, dismiss returns focus, axe scan on `.credential-reveal`. |
| Creation outcome status | `member-onboarding-hardening.spec.ts:402` | `role="status"` with an accessible name; axe scan on the live region. |
| First-login and expired-credential forms | `member-onboarding-hardening.spec.ts:426`, `:467` | Labelled inputs, error `role="alert"`, axe scan on `.auth-form`. |
| Onboarding profile step | `member-onboarding-hardening.spec.ts:498` | Field-level guidance, error announcement, axe scan on `.onboarding`. |

## Execution ledger

| Date | Run | Result | Artefacts |
| --- | --- | --- | --- |
| 2026-12-03 | Full suite, 4 projects, 1 worker | **76 passed** (12.8 min) — JUnit `tests="76" failures="0" skipped="0"` | `test-results/junit.xml`, `playwright-report/index.html`, `test-results/timing.json`, `test-results/church-selector-timing.json` |

Browser builds used: Playwright 1.60.0 — Chromium 1223, Firefox 1522, WebKit 2287, system Microsoft Edge.
Chromium/Firefox/WebKit were reinstalled to match the pinned Playwright version; pre-existing
incompatible builds (1255/1572/2388) were not used.
