/**
 * Locale/overflow sweep for SC-006.
 *
 * Renders /login and /dashboard at 375px in all 7 locales against the production build and
 * reports document-level horizontal overflow plus the widest offending elements. The
 * dashboard is authenticated via a decoded-claims token and stubbed read-only endpoints.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://localhost:4173 node locale-sweep.mjs
 */
import { createRequire } from 'node:module'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://localhost:4173'
const locales = ['en', 'es', 'fr', 'ha', 'ig', 'tiv', 'yo']

const token = [
  btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' })),
  btoa(JSON.stringify({
    sub: 'locale-user',
    uid: 1,
    permissions: ['ROLE_SUPER_ADMIN'],
    must_change_password: false,
    onboarding_required: false,
    onboarding_missing: [],
    cred_state: 'ACTIVE',
    cred_epoch: 4,
    sec_state_v: 1,
  })),
  'locale-signature',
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

async function measure(page, route) {
  await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle', timeout: 60000 })
  await page.waitForTimeout(400)
  return page.evaluate(() => {
    const viewport = window.innerWidth
    const overflow = Math.max(0, document.documentElement.scrollWidth - viewport)
    const offenders = [...document.querySelectorAll('body *')]
      .map((el) => {
        const rect = el.getBoundingClientRect()
        return { tag: el.tagName.toLowerCase(), cls: String(el.className || '').slice(0, 60), right: Math.round(rect.right), width: Math.round(rect.width) }
      })
      .filter((item) => item.right > viewport + 1)
      .slice(0, 5)
    return { viewport, overflow, offenders }
  })
}

const browser = await chromium.launch({ headless: true })
const results = []
for (const locale of locales) {
  for (const route of ['/login', '/dashboard']) {
    const authenticated = route === '/dashboard'
    const context = await browser.newContext({ viewport: { width: 375, height: 812 } })
    await context.addInitScript(({ locale, token, authenticated }) => {
      localStorage.setItem('i18nextLng', locale)
      if (authenticated) localStorage.setItem('accessToken', token)
      else localStorage.removeItem('accessToken')
      localStorage.removeItem('refreshToken')
    }, { locale, token, authenticated })
    const page = await context.newPage()
    if (authenticated) {
      await page.route('**/api/v1/me/permissions', (r) =>
        r.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(['ROLE_SUPER_ADMIN']) }))
      await page.route('**/api/v1/dashboard/counters', (r) =>
        r.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(counters) }))
    }
    await page.route('**/api/**', (r) =>
      r.fulfill({ status: 200, contentType: 'application/json', body: '{}' }))
    results.push({ locale, route, ...(await measure(page, route)) })
    await context.close()
  }
}
await browser.close()

console.log(JSON.stringify(results, null, 2))
