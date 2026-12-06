/**
 * T096 — render every route in all 7 locales at 1920/768/375 and record overflow/clipping.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://127.0.0.1:3000 node locale-sweep-all.mjs
 *
 * Output: JSON result file plus a markdown summary on stdout. The script never mutates
 * server data; it only navigates and measures layout.
 */
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://127.0.0.1:3000'
const outFile = process.env.OUT_FILE || '/tmp/locale-sweep-all.json'

function readEnvFile(file) {
  const values = {}
  if (!fs.existsSync(file)) return values
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const match = line.match(/^([A-Z0-9_]+)=(.*)$/)
    if (!match) continue
    values[match[1]] = match[2].trim().replace(/^"(.*)"$/, '$1')
  }
  return values
}

const env = readEnvFile(path.join(webRoot, '.env.e2e'))
const username = process.env.PROFILE_E2E_USERNAME || env.PROFILE_E2E_USERNAME
const password = process.env.PROFILE_E2E_PASSWORD || env.PROFILE_E2E_PASSWORD
const memberId = env.E2E_ASSIGNEE_A_MEMBER_ID || '8'
const churchId = env.E2E_PARENT_CHURCH_ID || '6'

const locales = ['en', 'es', 'fr', 'ha', 'ig', 'tiv', 'yo']
const viewports = [
  { name: '1920', width: 1920, height: 1080 },
  { name: '768', width: 768, height: 1024 },
  { name: '375', width: 375, height: 812 },
]

const publicRoutes = [
  ['login', '/login'],
  ['forgot-password', '/forgot-password'],
  ['reset-password', '/reset-password'],
  ['not-found', '/this-route-does-not-exist'],
]

const authRoutes = [
  ['root', '/'],
  ['first-login', '/first-login'],
  ['onboarding', '/onboarding'],
  ['dashboard', '/dashboard'],
  ['search', '/search?q=e2e'],
  ['members', '/members'],
  ['admins', '/admins'],
  ['announcements', '/announcements'],
  ['contributions', '/contributions'],
  ['churches', '/churches'],
  ['churches-detail', `/churches/${churchId}`],
  ['pastors', '/pastors'],
  ['pastors-detail', `/pastors/${memberId}`],
  ['elders', '/elders'],
  ['elders-detail', `/elders/${memberId}`],
  ['deacons', '/deacons'],
  ['deacons-detail', `/deacons/${memberId}`],
  ['members-by-user', '/members/by-user/3'],
  ['member-detail', `/members/${memberId}`],
  ['projects', '/projects'],
  ['notifications', '/notifications'],
  ['settings', '/settings'],
  ['profile', '/profile'],
]

const measure = async (page) => page.evaluate(() => {
  const root = document.documentElement
  const viewportWidth = root.clientWidth
  const overflowPx = Math.max(0, root.scrollWidth - viewportWidth)
  const offenders = []
  const clipped = []

  for (const element of document.querySelectorAll('body *')) {
    if (!(element instanceof HTMLElement)) continue
    const style = getComputedStyle(element)
    if (style.display === 'none' || style.visibility === 'hidden') continue
    const rect = element.getBoundingClientRect()
    if (rect.width === 0 || rect.height === 0) continue

    if (rect.right > viewportWidth + 1 && rect.left < viewportWidth) {
      offenders.push({
        tag: element.tagName.toLowerCase(),
        cls: String(element.className).slice(0, 60),
        right: Math.round(rect.right),
      })
    }
    const overflowX = style.overflowX
    if ((overflowX === 'hidden' || overflowX === 'clip') && element.scrollWidth > element.clientWidth + 2) {
      // `sr-only` and similar visually-hidden helpers clip by design.
      if (/\bsr-only\b|\bvisually-hidden\b/.test(String(element.className))) continue
      clipped.push({
        tag: element.tagName.toLowerCase(),
        cls: String(element.className).slice(0, 60),
        scrollWidth: element.scrollWidth,
        clientWidth: element.clientWidth,
      })
    }
  }

  return {
    overflowPx,
    offenders: offenders.slice(0, 5),
    clipped: clipped.slice(0, 5),
    title: document.title,
    heading: (document.querySelector('h1, h2')?.textContent || '').trim().slice(0, 80),
    submitLabel: (document.querySelector('button[type="submit"], form button')?.textContent || '').trim().slice(0, 60),
    finalPath: `${location.pathname}${location.search}`,
  }
})

const browser = await chromium.launch({ headless: true })
const results = []

const initLocale = (lng) => {
  try { localStorage.setItem('i18nextLng', lng) } catch { /* ignore */ }
}

async function gotoWithRetry(page, url) {
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      await page.goto(url, { waitUntil: 'networkidle', timeout: 45000 })
      return
    } catch {
      await page.waitForTimeout(1000)
    }
  }
}

async function signIn(page) {
  await gotoWithRetry(page, `${baseURL}/login`)
  if (/\/dashboard/.test(page.url())) return
  try {
    await page.getByLabel('Username').waitFor({ state: 'visible', timeout: 20000 })
  } catch {
    await gotoWithRetry(page, `${baseURL}/login`)
    await page.getByLabel('Username').waitFor({ state: 'visible', timeout: 30000 })
  }
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: /sign in/i }).click()
  await page.waitForURL(/\/dashboard/, { timeout: 45000 })
  await page.waitForLoadState('networkidle').catch(() => {})
  await page.locator('.page').first().waitFor({ state: 'visible', timeout: 30000 }).catch(() => {})
  await page.waitForTimeout(500)
}

async function setStoredLocale(page, lng) {
  for (let attempt = 0; attempt < 3; attempt += 1) {
    try {
      await page.evaluate((value) => localStorage.setItem('i18nextLng', value), lng)
      return
    } catch {
      await page.waitForLoadState('domcontentloaded').catch(() => {})
      await page.waitForTimeout(300)
    }
  }
  throw new Error(`could not set stored locale ${lng}`)
}

for (const viewport of viewports) {
  const contextOptions = { viewport: { width: viewport.width, height: viewport.height } }

  // Public routes are rendered in a fresh, unauthenticated context per locale.
  for (const locale of locales) {
    const publicContext = await browser.newContext(contextOptions)
    await publicContext.addInitScript(initLocale, locale)
    const publicPage = await publicContext.newPage()
    for (const [slug, route] of publicRoutes) {
      await gotoWithRetry(publicPage, `${baseURL}${route}`)
      await publicPage.waitForTimeout(200)
      const metrics = await measure(publicPage)
      results.push({ locale, viewport: viewport.name, slug, route, auth: false, ...metrics })
    }
    await publicContext.close()
    process.stdout.write(`public done ${locale}@${viewport.name}\n`)
  }

  // One authenticated session per viewport; switching the stored locale and
  // reloading re-initialises i18next without another login (avoids hammering
  // the auth endpoint and the associated rate limiting).
  const authContext = await browser.newContext(contextOptions)
  const authPage = await authContext.newPage()
  await signIn(authPage)
  for (const locale of locales) {
    await setStoredLocale(authPage, locale)
    await authPage.reload({ waitUntil: 'networkidle', timeout: 45000 }).catch(() => {})
    for (const [slug, route] of authRoutes) {
      await gotoWithRetry(authPage, `${baseURL}${route}`)
      await authPage.waitForTimeout(200)
      const metrics = await measure(authPage)
      results.push({ locale, viewport: viewport.name, slug, route, auth: true, ...metrics })
    }
    process.stdout.write(`auth done ${locale}@${viewport.name}\n`)
  }
  await authContext.close()
}

await browser.close()
fs.writeFileSync(outFile, JSON.stringify(results, null, 2))

const summary = []
for (const viewport of viewports) {
  for (const locale of locales) {
    const rows = results.filter((r) => r.locale === locale && r.viewport === viewport.name)
    const overflow = rows.filter((r) => r.overflowPx > 0)
    const clipped = rows.filter((r) => r.clipped.length > 0)
    const worst = rows.reduce((max, r) => Math.max(max, r.overflowPx), 0)
    summary.push({
      locale,
      viewport: viewport.name,
      routes: rows.length,
      overflowRoutes: overflow.map((r) => `${r.slug}:${r.overflowPx}px`),
      clippedRoutes: clipped.map((r) => r.slug),
      worstOverflowPx: worst,
    })
  }
}

console.log(JSON.stringify(summary, null, 2))

const localeProbe = locales.map((locale) => {
  const row = results.find((r) => r.locale === locale && r.slug === 'login' && r.viewport === '1920')
  return { locale, loginHeading: row?.heading ?? '(missing)', loginSubmit: row?.submitLabel ?? '(missing)' }
})
console.log(JSON.stringify(localeProbe, null, 2))
console.log(`WROTE ${outFile}`)
