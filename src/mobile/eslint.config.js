import js from '@eslint/js'
import globals from 'globals'
import react from 'eslint-plugin-react'
import reactHooks from 'eslint-plugin-react-hooks'
import reactNative from 'eslint-plugin-react-native'
import security from 'eslint-plugin-security'
import tseslint from 'typescript-eslint'

// Feature-module boundaries and one-way imports (028-platform-stabilization
// T009). A feature lives in src/features/<feature>/ and splits into
// components/ (views), hooks/, validation/, and api/. The allowed flow is
// views -> hooks -> validation/api. A feature imports its own files relatively
// and may use the shared modules (src/components, src/hooks, src/api,
// src/security, src/theme) only. Composition code (App, navigation) imports a
// feature through its entry point, never through its internals.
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
    group: ['**/App', '**/App.tsx', '**/navigation/**', '**/index.js'],
    message: 'A feature does not depend on app composition (App, navigation).',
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

// Article VIII size gates (028-platform-stabilization T009). Views stay at 180
// lines, logic (hooks, services, adapters, security) at 200, and tests at 300.
// Blank lines and comments do not count toward the ceiling.
const sizeRules = (max) => ({
  'max-lines': ['error', { max, skipBlankLines: true, skipComments: true }],
  'max-lines-per-function': ['error', { max: 35, skipBlankLines: true, skipComments: true }],
  complexity: ['error', 10],
})

export default tseslint.config(
  {
    ignores: [
      'node_modules/**',
      '.expo/**',
      'dist/**',
      'build/**',
      'coverage/**',
      '**/*.min.js',
    ],
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  {
    files: ['**/*.{ts,tsx}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      parserOptions: {
        ecmaFeatures: { jsx: true },
      },
      globals: {
        ...globals.node,
        ...globals.es2021,
        __DEV__: 'readonly',
      },
    },
    plugins: {
      react,
      'react-hooks': reactHooks,
      'react-native': reactNative,
      security,
    },
    settings: {
      react: { version: 'detect' },
    },
    rules: {
      ...react.configs.flat.recommended.rules,
      ...react.configs.flat['jsx-runtime'].rules,
      ...reactHooks.configs.recommended.rules,
      ...reactNative.configs.all.rules,
      ...security.configs.recommended.rules,
      'react/prop-types': 'off',
      // React Native styles and API payloads use loosely typed envelopes;
      // tightening them is a separate refactor.
      '@typescript-eslint/no-explicit-any': 'off',
      '@typescript-eslint/no-unused-vars': ['error', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
      // Object lookups on typed records are a normal React Native pattern;
      // the remaining security rules still run.
      'security/detect-object-injection': 'off',
      // Styling rules from the plugin's "all" preset (color literals, property
      // ordering, inline styles) are pre-existing formatting concerns, not
      // correctness or security issues; the correctness rules stay enabled.
      'react-native/no-inline-styles': 'off',
      'react-native/no-color-literals': 'off',
      'react-native/sort-styles': 'off',
    },
  },
  {
    files: ['**/*.js'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'commonjs',
      globals: {
        ...globals.node,
      },
    },
    rules: {
      '@typescript-eslint/no-require-imports': 'off',
      '@typescript-eslint/no-var-requires': 'off',
    },
  },
  {
    files: ['e2e/**/*.js'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'commonjs',
      globals: {
        ...globals.node,
        ...globals.jest,
        // Detox E2E globals (no `detox` set in the `globals` package).
        device: 'readonly',
        element: 'readonly',
        by: 'readonly',
        waitFor: 'readonly',
      },
    },
    rules: {
      '@typescript-eslint/no-require-imports': 'off',
      '@typescript-eslint/no-var-requires': 'off',
    },
  },
  {
    files: ['**/*.test.{ts,tsx}', '**/__tests__/**/*.{ts,tsx}'],
    languageOptions: {
      globals: {
        ...globals.node,
        ...globals.jest,
      },
    },
    rules: {
      'react/display-name': 'off',
      'react-native/no-inline-styles': 'off',
    },
  },
  // Size gates: views (every .tsx file) at 180 lines.
  {
    files: ['**/*.tsx'],
    rules: sizeRules(180),
  },
  // Size gates: logic (every .ts file: hooks, services, adapters, security)
  // at 200 lines.
  {
    files: ['**/*.ts'],
    rules: sizeRules(200),
  },
  // Size gates: tests at 300 lines.
  {
    files: ['**/*.test.{ts,tsx}', '**/__tests__/**/*.{ts,tsx}'],
    rules: sizeRules(300),
  },
  // 028-platform-stabilization T009: composition code imports a feature
  // through its entry point, never its internals.
  {
    files: ['**/*.{ts,tsx}'],
    ignores: ['src/features/**', '**/*.test.{ts,tsx}', '**/__tests__/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: featureOutsidePatterns }],
    },
  },
  // 028-platform-stabilization T009: a feature never imports another feature
  // or app composition code.
  {
    files: ['src/features/**/*.{ts,tsx}'],
    ignores: ['**/*.test.{ts,tsx}', '**/__tests__/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: featureInsidePatterns }],
    },
  },
  // 028-platform-stabilization T009: feature-root files (index, types) reach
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
  // 028-platform-stabilization T009: one-way layer flow (views -> hooks ->
  // validation/api) and cross-feature isolation at each nesting depth.
  ...featureLayerConfigs,
)
