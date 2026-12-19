import js from '@eslint/js'
import globals from 'globals'
import react from 'eslint-plugin-react'
import reactHooks from 'eslint-plugin-react-hooks'
import security from 'eslint-plugin-security'
import tseslint from 'typescript-eslint'

// Feature-module boundaries and one-way imports (028-platform-stabilization
// T008). A feature lives in src/features/<feature>/ and splits into
// components/ (views), hooks/, validation/, and api/. The allowed flow is
// views -> hooks -> validation/api. A feature imports its own files relatively
// and may use the shared modules (src/components, src/hooks, src/services,
// src/shared) only. Composition code (pages, App) imports a feature through its
// entry point, never through its internals.
const featureOutsidePatterns = [
  {
    group: [
      '**/features/*/**',
      '!**/features/*/index',
      '!**/features/*/index.ts',
      '!**/features/*/index.tsx',
    ],
    message:
      'Import a feature through its entry point (features/<name>), not its internals.',
  },
]

const featureInsidePatterns = [
  {
    group: ['**/features/*', '**/features/*/**'],
    message:
      'A feature imports its own files relatively. Other features are out of bounds.',
  },
  {
    group: ['**/pages/**', '**/App', '**/App.tsx', '**/main.tsx'],
    message: 'A feature does not depend on app composition (pages, App, main).',
  },
]

const featureLayerPatterns = {
  // Views (components) render state from hooks. They never call API adapters
  // or validation.
  components: [
    {
      group: ['**/api', '**/api/**', '**/validation', '**/validation/**'],
      allowTypeImports: true,
      message:
        'Views call hooks. API access and validation belong behind a hook.',
    },
  ],
  // Hooks own orchestration and stay headless.
  hooks: [
    {
      group: ['**/components', '**/components/**'],
      message: 'Hooks stay headless and never import views.',
    },
  ],
  // Validation is a leaf: pure functions and types only.
  validation: [
    {
      group: ['**/api', '**/api/**', '**/hooks', '**/hooks/**', '**/components', '**/components/**'],
      allowTypeImports: true,
      message:
        'Validation is a leaf: it imports types and shared utilities only.',
    },
  ],
  // API adapters are a leaf: no UI, no hooks, no validation.
  api: [
    {
      group: ['**/hooks', '**/hooks/**', '**/components', '**/components/**', '**/validation', '**/validation/**'],
      allowTypeImports: true,
      message: 'API adapters are a leaf: no hooks, views, or validation.',
    },
  ],
}

// One config per layer and nesting depth. A file `ups` directories below its
// layer root reaches the features directory after `ups + 1` parent steps, so
// an import that goes that far and then into a directory targets another
// feature. Shared modules live one directory higher (src/), so they never
// match. Depth-specific entries repeat the layer patterns because flat config
// replaces, not merges, the options of a rule.
const featureLayerConfig = (layer, layerPatterns, ups) => {
  const depthGlob = ups === 0 ? '**/*' : `${'*/'.repeat(ups - 1)}*`
  const crossFeature =
    ups === 0
      ? []
      : [
          {
            // The character class keeps a following `..` segment from
            // satisfying the feature-name wildcard.
            group: [`${'../'.repeat(ups + 1)}[a-zA-Z0-9_-]*/**`],
            message:
              'A feature imports its own files relatively. Other features are out of bounds.',
          },
        ]

  return {
    files: [`src/features/*/${layer}/${depthGlob}.{ts,tsx}`],
    ignores: ['**/*.test.{ts,tsx}', '**/__tests__/**'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          patterns: [...featureInsidePatterns, ...layerPatterns, ...crossFeature],
        },
      ],
    },
  }
}

const featureLayerConfigs = Object.entries(featureLayerPatterns).flatMap(
  ([layer, layerPatterns]) =>
    [0, 1, 2, 3].map((ups) => featureLayerConfig(layer, layerPatterns, ups)),
)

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
  // 028-platform-stabilization T008: composition code imports a feature
  // through its entry point, never its internals.
  {
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['src/features/**', 'src/**/*.test.{ts,tsx}', 'src/test/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: featureOutsidePatterns }],
    },
  },
  // 028-platform-stabilization T008: a feature never imports another feature
  // or app composition code.
  {
    files: ['src/features/**/*.{ts,tsx}'],
    ignores: ['**/*.test.{ts,tsx}', '**/__tests__/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: featureInsidePatterns }],
    },
  },
  // 028-platform-stabilization T008: feature-root files (index, types) reach
  // another feature after one parent step; shared modules sit one level higher.
  {
    files: ['src/features/*/*.{ts,tsx}'],
    ignores: ['**/*.test.{ts,tsx}', '**/__tests__/**'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          patterns: [
            ...featureInsidePatterns,
            {
              group: ['../[a-zA-Z0-9_-]*/**'],
              message:
                'A feature imports its own files relatively. Other features are out of bounds.',
            },
          ],
        },
      ],
    },
  },
  // 028-platform-stabilization T008: one-way layer flow (views -> hooks ->
  // validation/api) and cross-feature isolation at each nesting depth.
  ...featureLayerConfigs,
)
