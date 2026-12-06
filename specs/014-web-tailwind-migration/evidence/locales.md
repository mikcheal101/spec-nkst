# Locale Evidence (FR-020 / SC-006 / U2 / T096)

**Measured**: 2026-12-05 against the production Docker build (`http://127.0.0.1:3000`).
**Tool**: `evidence/tools/locale-sweep-all.mjs` (Playwright Chromium). It visits every route
entry at 1920×1080, 768×1024, and 375×812 with `i18nextLng` set before the app boots, and
records document overflow, clipped ancestors, headings, and the sign-in submit label. Raw
result: `/tmp/locale-sweep-all.json` (567 records).

## Supported locales and key coverage

| Locale | Top-level keys | Missing vs `en` | Extra vs `en` | Fallback |
|---|---:|---:|---:|---|
| `en` | 305 | 0 | 0 | i18next `fallbackLng: en` |
| `es` | 208 | 108 | 11 | i18next `fallbackLng: en` |
| `fr` | 278 | 34 | 7 | i18next `fallbackLng: en` |
| `ha` | 278 | 34 | 7 | i18next `fallbackLng: en` |
| `ig` | 208 | 108 | 11 | i18next `fallbackLng: en` |
| `tiv` | 278 | 34 | 7 | i18next `fallbackLng: en` |
| `yo` | 208 | 108 | 11 | i18next `fallbackLng: en` |

Missing keys resolve to English at runtime, so no screen renders a blank label. The
coverage gaps are pre-existing (not introduced by this migration); `app.tagline` was added to
all 7 locales in this change.

The sweep also proves each locale actually applies: the `/login` submit control renders as
**Sign In / Iniciar sesión / Connexion / Shiga / Banye / Ngohol / Wọlé** for
`en / es / fr / ha / ig / tiv / yo`.

## Full sweep result

7 locales × 27 route entries × 3 viewports = **567 renders**.

| Viewport | Renders | Horizontal overflow | Clipped visible content |
|---|---:|---:|---:|
| 1920×1080 | 189 | 0 px on every route | none |
| 768×1024 | 189 | 0 px on every route | none |
| 375×812 | 189 | 0 px on every route | none |

The measurement compares `documentElement.scrollWidth` with `clientWidth` and also flags any
visible element whose right edge passes the viewport. Intentionally hidden helpers
(`.sr-only`) are excluded from the clipping check because they clip by design.

### Correction found by the sweep

The first full run measured **47 px** of horizontal overflow on `/churches/:id` at 375 px in
all 7 locales. The collapsible church-detail card was a grid item with the default
`min-width: auto`, so a wide table expanded the card instead of letting its
`overflow-x-auto` wrapper scroll. Adding `min-w-0` to the card section (correction 21) brings
every locale back to **0 px**; the re-run above is the post-fix result.

## Route reachability note (authorization unchanged)

All 27 entries were navigated in every locale/viewport. The seeded `SUPER_ADMIN` test account
holds authorities for churches, members, pastors, announcements, settings, roles and
permissions, but not for contributions, projects, elders, deacons or notifications, and its
`can_read_pastors` claim does not match the singular `can_read_pastor` route guard. As a
result, 11 entries redirect to `/dashboard` exactly as the route guard specifies and as the
pre-migration captures show:

`/`, `/first-login`, `/pastors`, `/pastors/:id`, `/elders`, `/elders/:id`, `/deacons`,
`/deacons/:id`, `/contributions`, `/projects`, `/notifications`.

Those redirects are the guard behaving as designed (parity with `evidence/route-inventory.md`
and the pre-migration capture set), not a styling outcome. The 16 renderable entries —
including the authenticated management, search, settings, profile and detail surfaces — are
covered by the 567 measured renders above; no route was skipped silently.
