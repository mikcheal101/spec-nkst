/**
 * Measures dashboard primary-content timing and CLS on the production build.
 *
 * Usage:
 *   PERF_URL=http://127.0.0.1:4173/dashboard node perf-measure.mjs
 *
 * The dashboard is authenticated. This script seeds a syntactically valid access token
 * (the client only decodes claims, it does not verify the signature) and stubs the two
 * read-only endpoints the shell/dashboard call, so the measurement isolates presentation
 * cost and never touches a real backend.
 */
import { createRequire } from 'node:module'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || path.resolve(process.cwd())
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const url = process.env.PERF_URL || 'http://127.0.0.1:4173/dashboard'
const iterations = Number(process.env.PERF_ITERATIONS || 3)

const token = [
  btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' })),
  btoa(JSON.stringify({
    sub: 'perf-user',
    uid: 1,
    permissions: ['ROLE_SUPER_ADMIN'],
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [],
    cred_state: 'ACTIVE',
    cred_epoch: 4,
    sec_state_v: 1,
  })),
  'perf-signature',
].join('.')

const counters = {
  dailyMessage: null,
  members: 1284,
  contributions: 12450800,
  churches: 36,
  projects: 12,
  announcements: 8,
  availability: {
    members: { status: 'AVAILABLE' },
    contributions: { status: 'AVAILABLE' },
    churches: { status: 'AVAILABLE' },
    projects: { status: 'AVAILABLE' },
    announcements: { status: 'AVAILABLE' },
  },
}

const profiles = {
  'fast-3g': { latency: 150, download: (1.6 * 1024 * 1024) / 8, upload: (750 * 1024) / 8, cpu: 4 },
  '4g': { latency: 170, download: (9 * 1024 * 1024) / 8, upload: (1.5 * 1024 * 1024) / 8, cpu: 4 },
}

const median = (values) => {
  const sorted = [...values].sort((a, b) => a - b)
  const mid = Math.floor(sorted.length / 2)
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2
}

const results = {}

const browser = await chromium.launch({ headless: true })
for (const [name, profile] of Object.entries(profiles)) {
  const samples = []
  for (let i = 0; i < iterations; i += 1) {
    const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
    await context.addInitScript(({ token, counters }) => {
      localStorage.setItem('accessToken', token)
      localStorage.removeItem('refreshToken')
      localStorage.setItem('i18nextLng', 'en')
      window.__perf = { lcp: 0, cls: 0, primaryContentAt: 0 }
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) window.__perf.lcp = entry.startTime
      }).observe({ type: 'largest-contentful-paint', buffered: true })
      new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) {
          if (!entry.hadRecentInput) window.__perf.cls += entry.value
        }
      }).observe({ type: 'layout-shift', buffered: true })
      window.__counters = counters
    }, { token, counters })

    const page = await context.newPage()
    await page.route('**/api/v1/me/permissions', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(['ROLE_SUPER_ADMIN']) }))
    await page.route('**/api/v1/dashboard/counters', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(counters) }))
    await page.route('**/api/**', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: '{}' }))

    const cdp = await context.newCDPSession(page)
    await cdp.send('Network.enable')
    await cdp.send('Network.emulateNetworkConditions', {
      offline: false,
      latency: profile.latency,
      downloadThroughput: profile.download,
      uploadThroughput: profile.upload,
    })
    await cdp.send('Emulation.setCPUThrottlingRate', { rate: profile.cpu })

    const started = Date.now()
    await page.goto(url, { waitUntil: 'commit', timeout: 90000 })
    await page.waitForSelector('.stat-card-value', { state: 'visible', timeout: 90000 })
    const contentMs = Date.now() - started
    await page.evaluate((at) => { window.__perf.primaryContentAt = at }, contentMs)
    await page.waitForTimeout(1500)
    const metrics = await page.evaluate(() => window.__perf)
    const cards = await page.locator('.stat-card-value').count()
    samples.push({ contentMs, lcp: metrics.lcp, cls: metrics.cls, cards })
    await context.close()
  }
  results[name] = {
    profile,
    samples,
    medianContentMs: median(samples.map((s) => s.contentMs)),
    medianLcpMs: median(samples.map((s) => s.lcp)),
    maxCls: Math.max(...samples.map((s) => s.cls)),
  }
}
await browser.close()

console.log(JSON.stringify({ url, iterations, results }, null, 2))
