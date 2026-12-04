import fs from 'node:fs'
import path from 'node:path'
import { defineConfig, devices } from '@playwright/test'
import { loadEnvFile, resolveEnvValue } from './scripts/prepare-e2e-auth.mjs'

// Local E2E credentials and endpoints come from a gitignored .env.e2e file.
// CI still wins: real environment variables are never overwritten.
const localEnvPath = path.resolve(process.cwd(), '.env.e2e')
const localEnv = loadEnvFile(localEnvPath)
for (const [key, value] of localEnv) {
  if (value && process.env[key] === undefined) process.env[key] = value
}
const baseURL = resolveEnvValue('PLAYWRIGHT_BASE_URL', 'http://127.0.0.1:3000', process.env, localEnv)

const edgeExecutable = process.env.PLAYWRIGHT_EDGE_PATH
const hasMsEdge = edgeExecutable
  ? fs.existsSync(edgeExecutable)
  : process.platform === 'darwin'
    ? fs.existsSync('/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge')
    : process.platform === 'win32'
      ? true
      : fs.existsSync('/usr/bin/microsoft-edge') || fs.existsSync('/usr/bin/microsoft-edge-stable')

if (!hasMsEdge) {
  // Missing Edge must not prevent unrelated suites from loading this config.
  // The edge project is still declared; running it will report the missing browser.
  console.warn(
    'Microsoft Edge was not found. Install Edge (https://www.microsoft.com/edge) or set ' +
      'PLAYWRIGHT_EDGE_PATH to a valid executable before running the Edge E2E project.',
  )
}

// Playwright treats `channel` and `executablePath` as mutually exclusive.
// Honor an explicitly configured path; otherwise use the installed channel.
const edgeLaunchOptions = edgeExecutable
  ? { executablePath: edgeExecutable }
  : { channel: 'msedge' as const }

export default defineConfig({
  testDir: '.',
  testMatch: ['e2e/**/*.spec.ts', 'tests/**/*.spec.ts'],
  testIgnore: ['**/node_modules/**', '**/dist/**'],
  timeout: 60000,
  expect: { timeout: 15000 },
  fullyParallel: false,
  // The E2E suite runs against a single shared Docker stack and mutates
  // churches/members/announcements. Serial execution keeps state deterministic.
  workers: 1,
  retries: 0,
  reporter: [
    ['list'],
    ['html', { open: 'never' }],
    ['junit', { outputFile: 'test-results/junit.xml' }],
  ],
  outputDir: 'test-results',
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1920, height: 1080 }, baseURL: baseURL, headless: true } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'], viewport: { width: 1920, height: 1080 }, baseURL: baseURL, headless: true } },
    { name: 'webkit', use: { ...devices['Desktop Safari'], viewport: { width: 1920, height: 1080 }, baseURL: baseURL, headless: true } },
    { name: 'edge', use: { ...devices['Desktop Edge'], ...edgeLaunchOptions, viewport: { width: 1920, height: 1080 }, baseURL: baseURL, headless: true } },
    // The scoping journeys also run at tablet and mobile widths so the
    // 1920/768/375 matrix is exercised by explicit projects.
    {
      name: 'chromium-tablet',
      testMatch: '**/church-admin-member-scoping.spec.ts',
      use: { ...devices['Desktop Chrome'], viewport: { width: 768, height: 1024 }, baseURL: baseURL, headless: true },
    },
    {
      name: 'chromium-mobile',
      testMatch: '**/church-admin-member-scoping.spec.ts',
      use: { ...devices['Desktop Chrome'], viewport: { width: 375, height: 812 }, baseURL: baseURL, headless: true },
    },
  ],
  use: {
    baseURL: baseURL,
    // Drive the app's reduced-motion mode for every project. Without it, the dialog's
    // full-screen backdrop blur drops headless WebKit to ~1 fps in CI, so Playwright's
    // rAF-based stability check burns seconds before it dispatches a click. This is an
    // explicitly supported app mode, and it keeps UX timing assertions about the app
    // instead of about the rasterizer.
    //
    // Playwright Test has no top-level `reducedMotion` shortcut (setting it there is
    // silently ignored); forward the browser-context option explicitly.
    contextOptions: { reducedMotion: 'reduce' },
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
    video: 'retain-on-failure',
  },
})
