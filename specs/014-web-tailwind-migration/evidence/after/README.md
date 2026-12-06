# Post-migration screenshots (T036 / T045 / T059 / T069)

**Captured**: 2026-12-05
**Source**: production Docker build (`docker compose build web`), served at
`http://127.0.0.1:3000`, signed in with the generated E2E super-admin (`.env.e2e`).
**Tool**: `evidence/tools/capture-after-screenshots.mjs` (Playwright Chromium).

Each story folder holds PNGs named `<slug>-<width>.png` at 1920 / 768 / 375.

| Story | Surfaces |
|---|---|
| `us1` | `/login`, `/forgot-password`, `/reset-password` |
| `us2` | `/dashboard` (top), `/dashboard#counters` |
| `us3` | `/members`, `/members/8`, `/churches`, `/churches/6`, `/admins` |
| `us4` | `/contributions`, `/announcements`, `/projects`, `/notifications`, `/search?q=e2e` |
| `us5` | `/settings`, `/profile` |

**Total**: 17 surfaces × 3 viewports = **51 PNGs**.

## Notes

- The E2E super-admin role (`SUPER_ADMIN`) has no `CONTRIBUTIONS:*` or `PROJECTS:*`
  permissions, so `/contributions` and `/projects` render the same access-denied dashboard
  as the pre-migration baseline (`evidence/before/contributions/`, `before/projects/`).
  This is unchanged authorization behavior, not a styling regression; the converted finance
  and project surfaces are covered by their component tests and by an authorized-user run
  in a permission-complete environment.
- Scope-denied, read-only, and sub-church-admin states at 1920/768/375 are exercised by
  `e2e/church-admin-member-scoping.spec.ts` (mock-scoped token projects
  `chromium`, `chromium-tablet`, `chromium-mobile`), which passes after the hook
  restoration; the generic capture above uses the full-access super-admin view.
- No corrected visual inconsistency was needed after comparing these captures with
  `evidence/before/`; see `corrections.md`.
