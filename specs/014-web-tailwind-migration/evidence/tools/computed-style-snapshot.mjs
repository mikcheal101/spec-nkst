/**
 * Computed-style snapshot for visual parity checks (T099).
 *
 * Captures the computed CSS of every element in document order for representative routes.
 * Run before and after a styling conversion, then diff the JSON files.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://localhost:4173 OUT=/tmp/styles-before.json node computed-style-snapshot.mjs
 */
import fs from 'node:fs'
import { createRequire } from 'node:module'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://localhost:4173'
const out = process.env.OUT || '/tmp/styles.json'

const token = [
  btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' })),
  btoa(JSON.stringify({
    sub: 'style-user', uid: 1, permissions: ['ROLE_SUPER_ADMIN'],
    must_change_password: false, onboarding_required: false, onboarding_missing: [],
    cred_state: 'ACTIVE', cred_epoch: 4, sec_state_v: 1,
  })),
  'style-signature',
].join('.')

const counters = {
  dailyMessage: null, members: 1284, contributions: 12450800, churches: 36,
  projects: 12, announcements: 8,
  availability: Object.fromEntries(['members', 'contributions', 'churches', 'projects', 'announcements']
    .map((name) => [name, { status: 'AVAILABLE' }])),
}

const routes = [
  { path: '/login', auth: false },
  { path: '/dashboard', auth: true },
  { path: '/members', auth: true },
  { path: '/churches', auth: true },
  { path: '/settings', auth: true },
  { path: '/search?q=grace', auth: true },
]

const PROPS = [
  'display', 'position', 'top', 'right', 'bottom', 'left', 'width', 'height',
  'minWidth', 'maxWidth', 'minHeight', 'maxHeight',
  'marginTop', 'marginRight', 'marginBottom', 'marginLeft',
  'paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft',
  'color', 'backgroundColor', 'backgroundImage', 'fontSize', 'fontWeight', 'fontStyle',
  'fontFamily', 'lineHeight', 'letterSpacing', 'textAlign', 'textTransform', 'textDecorationLine',
  'whiteSpace', 'overflow', 'overflowX', 'overflowY',
  'borderTopWidth', 'borderRightWidth', 'borderBottomWidth', 'borderLeftWidth',
  'borderTopStyle', 'borderRightStyle', 'borderBottomStyle', 'borderLeftStyle',
  'borderTopColor', 'borderRightColor', 'borderBottomColor', 'borderLeftColor',
  'borderRadius', 'boxShadow', 'gap', 'rowGap', 'columnGap',
  'flexGrow', 'flexShrink', 'flexBasis', 'flexDirection', 'flexWrap',
  'alignItems', 'justifyContent', 'gridTemplateColumns', 'gridColumn',
  'zIndex', 'opacity', 'cursor', 'pointerEvents', 'visibility', 'transform',
]

const browser = await chromium.launch({ headless: true })
const result = {}
for (const route of routes) {
  const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
  await context.addInitScript(({ token, auth }) => {
    localStorage.setItem('i18nextLng', 'en')
    if (auth) localStorage.setItem('accessToken', token)
    else localStorage.removeItem('accessToken')
    localStorage.removeItem('refreshToken')
  }, { token, auth: route.auth })
  const page = await context.newPage()
  if (route.auth) {
    await page.route('**/api/v1/me/permissions', (r) => r.fulfill({
      status: 200, contentType: 'application/json', body: JSON.stringify(['ROLE_SUPER_ADMIN']),
    }))
    await page.route('**/api/v1/dashboard/counters', (r) => r.fulfill({
      status: 200, contentType: 'application/json', body: JSON.stringify(counters),
    }))
  }
  await page.route('**/api/**', (r) => r.fulfill({
    status: 200, contentType: 'application/json', body: '[]',
  }))
  await page.goto(`${baseURL}${route.path}`, { waitUntil: 'networkidle', timeout: 60000 })
  await page.waitForTimeout(600)
  result[route.path] = await page.evaluate((props) => [...document.querySelectorAll('body *')].map((el) => {
    const elStyle = getComputedStyle(el)
    const values = {}
    for (const prop of props) values[prop] = elStyle[prop]
    return {
      tag: el.tagName.toLowerCase(),
      cls: String(el.className || '').slice(0, 120),
      values,
    }
  }), PROPS)
  await context.close()
}
await browser.close()
fs.writeFileSync(out, JSON.stringify(result, null, 2))
console.log(`wrote ${out}: ${Object.entries(result).map(([k, v]) => `${k}=${v.length}`).join(', ')}`)
