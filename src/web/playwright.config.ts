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
    { name: 'chromium', use: { ...devices['Desktop Chrome'], baseURL: baseURL, headless: true } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'], baseURL: baseURL, headless: true } },
    { name: 'webkit', use: { ...devices['Desktop Safari'], baseURL: baseURL, headless: true } },
    { name: 'edge', use: { ...devices['Desktop Edge'], ...edgeLaunchOptions, baseURL: baseURL, headless: true } },
  ],
  use: {
    baseURL: baseURL,
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
    video: 'retain-on-failure',
  },
})
