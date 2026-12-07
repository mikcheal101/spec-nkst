# T003 — Locale-Key Inventory (touched pages vs bundles)

Scope: locale keys referenced by touched pages vs bundles in `src/web/src/shared/i18n/`
(`en/es/fr/ha/ig/tiv/yo.json` + `i18n.ts`). No source files modified.

## 1. Keys referenced by `src/web/src/pages/Profile.tsx` (verbatim, `grep -o t('...')` + dynamic)

`profile.account.*` (10, all in `AccountProfileSection`, lines 72-143):

- `profile.account.saved` (:72), `profile.account.clearNotAllowed` (:77),
  `profile.account.saveFailed` (:88), `profile.account.title` (:94),
  `profile.account.description` (:95), `profile.account.incomplete` (:98),
  `profile.account.goToOnboarding` (:99), `profile.account.clear` (:127),
  `profile.account.clearWarning` (:135), `profile.account.confirmClear` (:143)

`onboarding.*` via dynamic template `t(`onboarding.fields.${field}`)` (:105 → `fullName|email|phoneNumber`)
plus `onboarding.conflicts.email` (:81), `onboarding.conflicts.phone` (:85).

Other Profile keys (present in `en.json`, listed for exclusion): `profile.title`,
`profile.description`, `profile.tab.personalInfo|security`, `profile.currentPassword`,
`profile.newPassword`, `profile.confirmPassword`, `profile.updatePassword`,
`profile.passwordChanged`, `profile.updateSuccess`, `profile.churchAdmin`, `profile.superAdmin`,
`members.firstName|lastName|middleName|email`, `auth.phoneNumber|username`, `common.*`, `validation.*`.

## 2. Bundle presence matrix

`profile.account.*` (all 10 keys) and the entire `onboarding.*` namespace:

| Locale | `profile` top-level | `profile.account.*` (×10) | `onboarding.*` (namespace) |
|---|---|---|---|
| `en.json` | present (:246-262) | **ALL MISSING** | **MISSING (entire namespace)** |
| `es.json` | **MISSING entirely** | **ALL MISSING** | **MISSING (entire namespace)** |
| `fr.json` | present (:189+) | **ALL MISSING** | **MISSING (entire namespace)** |
| `ha.json` | present (:189+) | **ALL MISSING** | **MISSING (entire namespace)** |
| `ig.json` | **MISSING entirely** | **ALL MISSING** | **MISSING (entire namespace)** |
| `tiv.json` | present (:211+) | **ALL MISSING** | **MISSING (entire namespace)** |
| `yo.json` | **MISSING entirely** | **ALL MISSING** | **MISSING (entire namespace)** |

Top-level key sets (from `i18n.ts` resources, fallback `en`): full bundles (`en/fr/ha/tiv`) carry
`app, auth, churches, common, contributions, credentials, dashboard, firstLogin, members, nav,
notifications, profile, scoping, search, settings, validation, verses`; partial bundles
(`es/ig/yo`) carry only `app, auth, churches, common, credentials, dashboard, firstLogin, members,
nav, scoping, search, validation` — i.e. **no `profile`, `contributions`, `settings`,
`notifications`** at all, so every key under those namespaces falls back to English there.

Blast radius beyond Profile: `onboarding.*` is referenced by `Onboarding.tsx` (~30 keys:
`onboarding.title/description/steps.*/fields.*/errors.*/save/saving/success.*`, verified by grep),
so the missing namespace leaks raw keys on the onboarding screen in **all 7 locales**, not just Profile.

## 3. Proof-of-leak: existing test asserts RAW keys

`src/web/src/pages/Profile.account.test.tsx:4-6` mocks `useTranslation` as identity
(`t: (key: string) => key`) and then asserts the raw keys as rendered UI text, e.g.:

- `:77-79` `getByLabelText('onboarding.fields.fullName' / '.email' / '.phoneNumber')`
- `:87,92-93` `getAllByText('profile.account.clear')`, `getByText('profile.account.clearWarning')`,
  `getByText('profile.account.confirmClear')`
- `:111-112,128,139,156,175` `profile.account.incomplete`, `profile.account.goToOnboarding`,
  `onboarding.conflicts.email/phone`, `profile.account.clearNotAllowed`, `profile.account.saveFailed`

These assertions pass only because the keys have no bundle values — the test file is a
fossil record of the leak (T020 must invert it to assert translated copy + zero raw keys).
