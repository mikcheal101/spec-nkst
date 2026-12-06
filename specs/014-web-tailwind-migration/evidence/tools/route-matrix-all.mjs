/**
 * T106 — render every route entry in Chrome, Firefox, Safari/WebKit, and Edge at
 * 1920/768/375 and record horizontal overflow / clipped visible content.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://127.0.0.1:3000 node route-matrix-all.mjs
 *
 * Output: JSON result file plus a markdown-ish summary on stdout. The script only
 * navigates and measures layout; it never mutates server data.
 */
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const playwright = require('playwright')

const baseURL = process.env.BASE_URL || 'http://127.0.0.1:3000'
const outFile = process.env.OUT_FILE || '/tmp/route-matrix-all.json'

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
const memberUserId = env.E2E_ASSIGNEE_A_USER_ID || '3'
const churchId = env.E2E_PARENT_CHURCH_ID || '6'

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
  ['members-by-user', `/members/by-user/${memberUserId}`],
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
    finalPath: `${location.pathname}${location.search}`,
  }
})

async function gotoWithRetry(page, url) {
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try {
      await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 45000 })
      await page.waitForTimeout(350)
      return
    } catch {
      await page.waitForTimeout(1000)
    }
  }
  throw new Error(`could not open ${url}`)
}

async function signIn(page) {
  await gotoWithRetry(page, `${baseURL}/login`)
  if (/\/dashboard/.test(page.url())) return
  await page.getByLabel('Username').waitFor({ state: 'visible', timeout: 30000 })
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: /sign in/i }).click()
  await page.waitForURL(/\/dashboard/, { timeout: 45000 })
  await page.waitForLoadState('networkidle').catch(() => {})
  await page.waitForTimeout(500)
}

function launchOptionsFor(browserName) {
  if (browserName === 'edge') {
    const executablePath = process.env.PLAYWRIGHT_EDGE_PATH
    return executablePath ? { executablePath } : { channel: 'msedge' }
  }
  return {}
}

const browsers = ['chromium', 'firefox', 'webkit', 'edge']
const results = []

for (const browserName of browsers) {
  let browser
  try {
    const type = browserName === 'edge' ? playwright.chromium : playwright[browserName]
    browser = await type.launch({ headless: true, ...launchOptionsFor(browserName) })
  } catch (error) {
    results.push({
      browser: browserName,
      viewport: '*',
      slug: '__launch__',
      route: '*',
      skipped: true,
      reason: String(error?.message || error).split('\n')[0],
    })
    process.stdout.write(`${browserName}: SKIP (${String(error?.message || error).split('\n')[0]})\n`)
    continue
  }

  // Public routes: fresh, unauthenticated context.
  for (const viewport of viewports) {
    const context = await browser.newContext({ viewport: { width: viewport.width, height: viewport.height } })
    const page = await context.newPage()
    for (const [slug, route] of publicRoutes) {
      await gotoWithRetry(page, `${baseURL}${route}`)
      results.push({ browser: browserName, viewport: viewport.name, slug, route, auth: false, ...(await measure(page)) })
    }
    await context.close()
  }

  // Authenticated routes: one login per browser, resized across the matrix.
  const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
  const page = await context.newPage()
  await signIn(page)
  for (const viewport of viewports) {
    await page.setViewportSize({ width: viewport.width, height: viewport.height })
    for (const [slug, route] of authRoutes) {
      await gotoWithRetry(page, `${baseURL}${route}`)
      results.push({ browser: browserName, viewport: viewport.name, slug, route, auth: true, ...(await measure(page)) })
    }
    process.stdout.write(`${browserName} auth done @${viewport.name}\n`)
  }
  await context.close()
  await browser.close()
}

fs.writeFileSync(outFile, JSON.stringify(results, null, 2))

const summary = []
for (const browserName of browsers) {
  const rows = results.filter((r) => r.browser === browserName && !r.skipped)
  for (const viewport of viewports) {
    const viewportRows = rows.filter((r) => r.viewport === viewport.name)
    const overflow = viewportRows.filter((r) => r.overflowPx > 0)
    const clipped = viewportRows.filter((r) => r.clipped.length > 0)
    summary.push({
      browser: browserName,
      viewport: viewport.name,
      routes: viewportRows.length,
      overflowRoutes: overflow.map((r) => `${r.slug}:${r.overflowPx}px`),
      clippedRoutes: clipped.map((r) => r.slug),
      worstOverflowPx: viewportRows.reduce((max, r) => Math.max(max, r.overflowPx), 0),
    })
  }
}

console.log(JSON.stringify(summary, null, 2))
const skipped = results.filter((r) => r.skipped)
if (skipped.length) console.log(JSON.stringify({ skipped }, null, 2))
console.log(`WROTE ${outFile}`)
