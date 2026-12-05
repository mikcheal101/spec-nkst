# 013 E2E Coverage Matrix

All journeys are implemented in `src/web/e2e/church-admin-member-scoping.spec.ts` and run in the
Playwright projects declared in `src/web/playwright.config.ts`.

| Project | Browser | Viewport | Scope |
|---------|---------|----------|-------|
| `chromium` | Chromium | 1920×1080 | Full spec |
| `firefox` | Firefox | 1920×1080 | Full spec |
| `webkit` | Safari/WebKit | 1920×1080 | Full spec |
| `edge` | Microsoft Edge | 1920×1080 | Full spec |
| `chromium-tablet` | Chromium | 768×1024 | Scoping spec |
| `chromium-mobile` | Chromium | 375×812 | Scoping spec |

The spec itself also loops the three canonical widths so keyboard/ARIA/layout checks run at
1920/768/375 even inside a desktop browser project.

| Acceptance area | Journey | Assertions | Cross-stack path |
|-----------------|---------|------------|------------------|
| US1 list scope | `lists and searches only the managed hierarchy…` | `A`/`A1` visible, `B` absent, server total `2`, no client filtering, a11y + no horizontal overflow | web → `/api/v1/members` |
| US1 search scope | same journey | `B`-only term yields the explicit no-match state and no `B` row | web → `/api/v1/members/search` |
| US1 non-disclosure | `an out-of-scope id is indistinguishable from a missing one` | identical `Member not found` text/body for id 404 and 999 | web → `/api/v1/members/{id}` |
| US1 empty scope | `an empty managed scope shows the explicit no-access empty state` | `scoping.noAccessEmptyState` + `role=status` | web → scoped member page with total `0` |
| US2 selector scope | `the add-member selector announces no managed churches` | `No churches are assigned to you...`, combobox remains operable | web → `/api/v1/churches` |
| US2 create denial | `a direct create with an unmanaged churchId is denied and creates nothing` | `403 AUTHZ_FORBIDDEN`, no member row | web → `POST /api/v1/members` |
| US3 self-role UX | covered by server journeys plus `the signed-in administrator has no self management actions` | no self Edit/Delete/Make-admin; another row still has Edit | web token `uid` → row `userId` |
| US3 direct denial | `a direct self deacon request is denied while an independent assignment succeeds` | `403 SELF_ROLE_CHANGE_FORBIDDEN`, no self role action in the row, other assignment `201` | web → `POST /api/v1/deacons` |
| US4 self-exclusion | `the signed-in administrator has no self management actions` | self row rendered read-only; no self mutation launchpad | web → scoped list |
| US5 read-only profile | `a MEMBERS:VIEW-only viewer sees identity and affiliation without privileged controls` | heading, name, church, no Edit/Delete/Make-admin | web → `/members/{id}/directory` |
| US5 account-only directory (T111) | `a MEMBERS:VIEW viewer opens an administrator account with no member row` | identity/affiliation read-only, no privileged controls | web → `/members/by-user/{userId}` → directory-by-user API |
| US5 non-disclosing account state (T111) | `a missing or out-of-scope account shows the same non-disclosing state` | identical unavailable state for missing and out-of-scope accounts | web → directory-by-user API `404` |
| US2 required church (T117) | `saving without a church focuses the selector, marks it invalid, and preserves entered values` | focus moves to selector, `aria-invalid="true"`, entered fields retained | web → Create member validation |
| US3 self-role from the UI (T117) | `the signed-in administrator has no self management actions` + direct denial journey | no self Edit/Delete/Make-admin; direct self mutation denied `403` | web token `uid` → scoped rows |
| Detail return state (T117) | `returning from a detail restores the list search, filter, sort, and page` | search text, filter, sort, and page survive the round trip | web → scoped list → detail → list |
| Accessibility / responsive | all journeys | `expectNoA11yViolations`, `expectNoHorizontalOverflow` at every project/viewport | web layout only |
| SC-008 first attempt | `e2e/sc-008-add-member-first-attempt.spec.ts` | records the submitted `churchId` for 20 first attempts, attaches `sc-008-first-attempt.json`, fails below 95% | web → `POST /api/v1/members` |

Measured 2026-12-04: `SC008_EVIDENCE attempts=20 successes=20 percentage=100.00 threshold=95` on
chromium, firefox, webkit, and edge (mocked backend). See `quickstart-evidence.md` §2 for the
automated-proxy caveat and the outstanding moderated run.

## Browser/viewport gaps

- Edge requires a local/CI Edge binary; the project is declared unconditionally and fails with an
  actionable message when the binary is missing.
- Mobile/tablet projects intentionally run only the scoping spec to keep the shared Docker seed
  fast; the full regression suite remains on the four desktop browser projects.
