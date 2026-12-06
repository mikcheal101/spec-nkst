# Pre-migration screenshots (T002)

**Captured**: 2026-12-05
**Source**: detached `git worktree` at `HEAD` (`bd285e5`) — the last Bootstrap-based
frontend, before any working-tree migration change.
**Tool**: `evidence/tools/capture-before-screenshots.mjs` (Playwright Chromium).

The worktree was served with `npx vite --port 5174 --mode production` so the checked-in
`.env.development` absolute API URLs do not bypass the Vite proxy. The live Docker backend
(auth `:81`, api-service `:82`, announcement `:83`) supplied real data, so these captures and
the post-migration captures differ only in styling.

## Layout

One folder per route slug, one PNG per viewport: `1920.png`, `768.png`, `375.png`.

| Slug | Route | Capture note |
|---|---|---|
| `root` | `/` | Redirects to `/login` |
| `login` | `/login` | Public |
| `forgot-password` | `/forgot-password` | Public |
| `reset-password` | `/reset-password` | Public |
| `first-login` | `/first-login` | Signed in; route guard redirects when rotation is not pending |
| `onboarding` | `/onboarding` | Signed in; route guard redirects when onboarding is complete |
| `dashboard` | `/dashboard` | Signed in |
| `search` | `/search?q=e2e` | Signed in |
| `members` | `/members` | Signed in |
| `admins` | `/admins` | Signed in |
| `announcements` | `/announcements` | Signed in |
| `contributions` | `/contributions` | Signed in |
| `churches` | `/churches` | Signed in |
| `churches-detail` | `/churches/6` | Signed in |
| `pastors` | `/pastors` | Signed in |
| `pastors-detail` | `/pastors/8` | Signed in |
| `elders` | `/elders` | Signed in |
| `elders-detail` | `/elders/8` | Signed in |
| `deacons` | `/deacons` | Signed in |
| `deacons-detail` | `/deacons/8` | Signed in |
| `members-by-user` | `/members/by-user/3` | Signed in |
| `member-detail` | `/members/8` | Signed in |
| `projects` | `/projects` | Signed in |
| `notifications` | `/notifications` | Signed in |
| `settings` | `/settings` | Signed in |
| `profile` | `/profile` | Signed in |
| `not-found` | `/this-route-does-not-exist` | Redirects to `/login` |

**Total**: 27 route entries × 3 viewports = **81 PNGs**.
