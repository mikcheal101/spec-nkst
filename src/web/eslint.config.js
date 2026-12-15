import js from '@eslint/js'
import globals from 'globals'
import react from 'eslint-plugin-react'
import reactHooks from 'eslint-plugin-react-hooks'
import security from 'eslint-plugin-security'
import tseslint from 'typescript-eslint'

export default tseslint.config(
  {
    ignores: [
      'node_modules/**',
      'dist/**',
      'build/**', // R3 #13: intentional — legacy CRA output dir; Vite emits dist/.
      'coverage/**',
      'coverage-json/**',
      'playwright-report/**',
      'test-results/**',
      'screenshots/**',
      'e2e/evidence/**',
      'scripts/**',
    ],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    files: ['src/**/*.{ts,tsx}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.es2021,
      },
    },
    plugins: {
      react,
      'react-hooks': reactHooks,
      security,
    },
    settings: {
      react: { version: 'detect' },
    },
    rules: {
      ...react.configs.flat.recommended.rules,
      ...react.configs.flat['jsx-runtime'].rules,
      ...reactHooks.configs.recommended.rules,
      ...security.configs.recommended.rules,
      // The application escapes user content through React; this rule flags
      // any JSX prop that receives a value, which is too broad to be useful.
      'react/no-danger': 'error',
      'react/prop-types': 'off',
      // Object lookups on typed records are a normal React/TS pattern; the
      // remaining security rules still run.
      'security/detect-object-injection': 'off',
      // Legacy API envelopes are typed as `any`; tightening them is a
      // separate refactor and not part of this feature.
      '@typescript-eslint/no-explicit-any': 'off',
      '@typescript-eslint/no-unused-vars': ['error', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
    },
  },
  {
    files: ['src/**/*.test.{ts,tsx}', 'src/test/**/*.{ts,tsx}'],
    languageOptions: {
      globals: {
        ...globals.node,
        ...globals.browser,
      },
    },
    rules: {
      // Anonymous render wrappers are idiomatic in tests and are never
      // mounted as named components.
      'react/display-name': 'off',
    },
  },
  // Article VIII scoped size gates for feature 024-web-portal-access-hardening
  // (T007). These rules cover touched and new files only. Pre-existing
  // over-ceiling files stay out of scope under active exception CE-023-01
  // and fail no build. E2E specs under e2e/ are not linted and stay excluded.
  {
    files: [
      'src/App.tsx',
      'src/components/LayoutNav.tsx',
      'src/components/SecurityGate.tsx',
      'src/pages/AnnouncementScheduleFields.tsx',
      'src/pages/AnnouncementRolesField.tsx',
      'src/pages/AnnouncementDialogShell.tsx',
    ],
    rules: {
      'max-lines': ['error', { max: 180, skipBlankLines: true, skipComments: true }],
      'max-lines-per-function': ['error', { max: 35, skipBlankLines: true, skipComments: true }],
      complexity: ['error', 10],
    },
  },
  {
    // Pre-existing function-length violations stay out of the build gate until
    // their owning story tasks refactor them into the ceiling (T038 covers
    // FirstLogin.tsx, T039 covers AuthContext.tsx, T051 covers
    // MemberBaptismFields.tsx). File length and complexity gates stay on.
    // T059 verifies full Article VIII conformance on every touched file.
    files: [
      'src/pages/FirstLogin.tsx',
      'src/pages/members/MemberBaptismFields.tsx',
      'src/pages/Members/MemberBaptismFields.tsx',
      'src/context/AuthContext.tsx',
    ],
    rules: {
      'max-lines': ['error', { max: 180, skipBlankLines: true, skipComments: true }],
      'max-lines-per-function': 'off',
      complexity: ['error', 10],
    },
  },
  {
    files: ['src/test/fixtures/portalRoles.ts'],
    rules: {
      'max-lines': ['error', { max: 200, skipBlankLines: true, skipComments: true }],
      'max-lines-per-function': ['error', { max: 35, skipBlankLines: true, skipComments: true }],
      complexity: ['error', 10],
    },
  },
  {
    files: [
      'src/App.denial.test.tsx',
      'src/App.routes.test.tsx',
      'src/pages/FirstLogin.signout.test.tsx',
      'src/pages/AnnouncementModal.layout.test.tsx',
      'src/pages/members/MemberBaptismFields.test.tsx',
    ],
    rules: {
      'max-lines': ['error', { max: 300, skipBlankLines: true, skipComments: true }],
      'max-lines-per-function': ['error', { max: 35, skipBlankLines: true, skipComments: true }],
      complexity: ['error', 10],
    },
  },
  {
    // CE-023-01: pre-existing over-ceiling file keeps narrow line-scoped edits
    // only. Size gates stay off here so it fails no build.
    files: ['src/services/api.ts'],
    rules: {
      'max-lines': 'off',
      'max-lines-per-function': 'off',
      complexity: 'off',
    },
  },
)
