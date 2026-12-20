/// <reference types="vitest/config" />
import { defineConfig, type ProxyOptions } from 'vite'
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'

/**
 * One dev-proxy entry. Browser origin headers are stripped so the dev server
 * forwards the same identity shape the nginx edge does.
 */
function upstream(target: string): ProxyOptions {
  return {
    target,
    changeOrigin: true,
    configure: (proxy) => {
      proxy.on('proxyReq', (proxyReq) => {
        proxyReq.removeHeader('origin')
        proxyReq.removeHeader('referer')
      })
    },
  }
}

export default defineConfig({
  plugins: [tailwindcss(), react()],
  server: {
    port: 5173,
    proxy: {
      '/api/v1/auth': upstream('http://localhost:81'),
      '/api/v1/roles': upstream('http://localhost:81'),
      // Auth-owned portal reads. Regex keys mirror nginx's `location ~` rules
      // and must precede the generic '/api/' entry: Vite matches proxy keys in
      // insertion order. Vite tests the regex against req.url (query included)
      // while nginx matches the path only, so every terminator also accepts `?`.
      '/api/v1/audit-logs': upstream('http://localhost:81'),
      '^/api/v1/me(/|\\?|$)': upstream('http://localhost:81'),
      '/api/v1/system-configurations': upstream('http://localhost:81'),
      // Nested user resources stay on api-service; nginx matches them before
      // the auth-owned user routes, so the dev proxy keeps the same order.
      // The id segment forbids `?` so query text can never divert a path that
      // nginx would keep on the auth-owned user routes.
      '^/api/v1/users/[^/?]+/(church-scopes|conversations)(/|\\?|$)': upstream('http://localhost:82'),
      '^/api/v1/users(/|\\?|$)': upstream('http://localhost:81'),
      '^/api/v1/profile/change-password(\\?|$)': upstream('http://localhost:81'),
      '/api/v1/announcements': upstream('http://localhost:83'),
      '/api/': upstream('http://localhost:82'),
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
       * `PastorDetail.tsx` was only edited for lint compliance (a stale
       * disable comment), not for this feature, so it keeps its pre-existing
       * baseline. `ChurchDetail.tsx` and `Settings.tsx` are in-scope (edited
       * for this feature) and are therefore NOT excluded here; they must clear
       * the gate.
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
