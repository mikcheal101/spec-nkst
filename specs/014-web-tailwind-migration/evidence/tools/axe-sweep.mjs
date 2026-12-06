/**
 * Axe WCAG 2.1 AA sweep for the converted auth and dashboard surfaces.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://localhost:4173 node axe-sweep.mjs
 */
import { createRequire } from 'node:module'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')
const AxeBuilder = require('@axe-core/playwright').default

const baseURL = process.env.BASE_URL || 'http://localhost:4173'

const token = [
  btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' })),
  btoa(JSON.stringify({
    sub: 'axe-user',
    uid: 1,
    permissions: ['ROLE_SUPER_ADMIN'],
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [],
    cred_state: 'ACTIVE',
    cred_epoch: 4,
    sec_state_v: 1,
  })),
  'axe-signature',
].join('.')

const counters = {
  dailyMessage: null,
  members: 1284,
  contributions: 12450800,
  churches: 36,
  projects: 12,
  announcements: 8,
  availability: Object.fromEntries(['members', 'contributions', 'churches', 'projects', 'announcements']
    .map((name) => [name, { status: 'AVAILABLE' }])),
}

const targets = [
  { route: '/login', authenticated: false },
  { route: '/dashboard', authenticated: true },
]
const viewports = [
  { name: '1920', width: 1920, height: 1080 },
  { name: '375', width: 375, height: 812 },
]

const browser = await chromium.launch({ headless: true })
const results = []
for (const viewport of viewports) {
  for (const target of targets) {
    const context = await browser.newContext({ viewport: { width: viewport.width, height: viewport.height } })
    await context.addInitScript(({ token, authenticated }) => {
      localStorage.setItem('i18nextLng', 'en')
      if (authenticated) localStorage.setItem('accessToken', token)
      else localStorage.removeItem('accessToken')
      localStorage.removeItem('refreshToken')
    }, { token, authenticated: target.authenticated })
    const page = await context.newPage()
    if (target.authenticated) {
      await page.route('**/api/v1/me/permissions', (r) =>
        r.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(['ROLE_SUPER_ADMIN']) }))
      await page.route('**/api/v1/dashboard/counters', (r) =>
        r.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(counters) }))
    }
    await page.route('**/api/**', (r) =>
      r.fulfill({ status: 200, contentType: 'application/json', body: '{}' }))
    await page.goto(`${baseURL}${target.route}`, { waitUntil: 'networkidle', timeout: 60000 })
    await page.waitForTimeout(300)
    const scan = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
    results.push({
      route: target.route,
      viewport: viewport.name,
      violations: scan.violations.map((v) => ({ id: v.id, impact: v.impact, nodes: v.nodes.length, help: v.help, detail: v.nodes.map((n) => ({ target: n.target, html: n.html, failureSummary: n.failureSummary })) })),
      counts: scan.violations.reduce((acc, v) => {
        acc[v.impact || 'unknown'] = (acc[v.impact || 'unknown'] || 0) + 1
        return acc
      }, {}),
    })
    await context.close()
  }
}
await browser.close()
console.log(JSON.stringify(results, null, 2))
