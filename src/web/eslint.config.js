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
)
