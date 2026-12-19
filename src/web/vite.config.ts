/// <reference types="vitest/config" />
import { defineConfig } from 'vite'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [tailwindcss(), react()],
  server: {
    port: 5173,
    proxy: {
      '/api/v1/auth': {
        target: 'http://localhost:81',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      '/api/v1/roles': {
        target: 'http://localhost:81',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      // Auth-owned portal reads. These must precede the generic '/api/' entry:
      // Vite matches proxy keys in insertion order, and nginx routes the same
      // paths to the auth service in production.
      '/api/v1/audit-logs': {
        target: 'http://localhost:81',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      '/api/v1/me': {
        target: 'http://localhost:81',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      '/api/v1/system-configurations': {
        target: 'http://localhost:81',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      // /api/v1/users is split between auth and api-service (nested
      // church-scopes/conversations), so dev keeps it on the generic route.
      '/api/v1/announcements': {
        target: 'http://localhost:83',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
      '/api/': {
        target: 'http://localhost:82',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            proxyReq.removeHeader('origin')
            proxyReq.removeHeader('referer')
          })
        },
      },
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: './src/test/setup.ts',
    css: true,
    testTimeout: 20000,
    exclude: ['e2e/**', 'tests/**', 'scripts/**', 'node_modules/**'],
    coverage: {
      provider: 'v8',
      reporter: ['text', 'text-summary', 'lcov'],
      include: ['src/**/*.{ts,tsx}'],
      /*
       * Pre-existing, untouched application code is excluded from the gate and
       * measured in specs/010-church-search-live-sync/coverage-baseline.md.
       * `Settings.tsx` and `PastorDetail.tsx` were only edited for lint
       * compliance (escaped entities / a stale disable comment), not for this
       * feature, so they keep their pre-existing baseline. `ChurchDetail.tsx`
       * is in-scope (edited for this feature) and is therefore NOT excluded
       * here; it must clear its per-file threshold below.
       */
      exclude: [
        'src/test/**',
        'src/**/*.test.{ts,tsx}',
        'src/**/*.d.ts',
        'src/vite-env.d.ts',
        'src/shared/i18n/**',
        'playwright.config.ts',
        'src/main.tsx',
        'src/hooks/useConfig.ts',
        'src/pages/PersonDetail.tsx',
        'src/pages/Settings.tsx',
        'src/pages/Notifications.tsx',
        'src/pages/PastorDetail.tsx',
        'src/shared/components/ConfirmDialog.tsx',
        'src/shared/components/SearchableSelect.tsx',
        'src/shared/utils/error.ts',
        'src/shared/utils/swal.ts',
      ],
      thresholds: {
        statements: 95,
        branches: 95,
        functions: 95,
        lines: 95,
        // In-scope feature files must independently clear 95% on every metric.
        'src/components/GlobalSearch.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/components/Layout.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/hooks/useGlobalSearch.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/hooks/queryInvalidation.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/hooks/useChurches.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/hooks/useDashboard.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/hooks/useAnnouncements.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/pages/Churches.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/pages/ChurchDetail.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/pages/Dashboard.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/pages/SearchResults.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/services/api.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        // T125: the pages/members review shims only re-export from features/members
        // and hold no executable lines, so they carry no threshold. The real
        // modules below are gated instead.
        'src/features/members/components/VerificationReviewQueue.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/components/VerificationReviewGuards.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/hooks/useVerificationQueue.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/components/VerificationReviewDialogs.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/components/VerificationReviewDialogParts.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/logic/verificationReviewDecisions.ts': { statements: 95, branches: 95, functions: 95, lines: 95 },
        'src/features/members/components/MemberRestrictedNotice.tsx': { statements: 95, branches: 95, functions: 95, lines: 95 },
      },
    },
  },
})
