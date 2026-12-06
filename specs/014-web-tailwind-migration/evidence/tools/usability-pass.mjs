/**
 * T098 — automated usability pass (keyboard-only, 200% zoom, focus visibility, target sizes,
 * no color-only status) against the production build.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://127.0.0.1:3000 node usability-pass.mjs
 */
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://127.0.0.1:3000'
const outFile = process.env.OUT_FILE || '/tmp/usability-pass.json'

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

const report = {
  keyboard: {},
  focus: [],
  targets: [],
  zoom: [],
  mobileNav: {},
  colorOnly: [],
  reducedMotion: {},
}

const browser = await chromium.launch({ headless: true })

async function signIn(page) {
  await page.goto(`${baseURL}/login`, { waitUntil: 'domcontentloaded' })
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: /sign in/i }).click()
  await page.waitForURL(/\/dashboard/, { timeout: 45000 })
  await page.waitForLoadState('networkidle').catch(() => {})
}

async function focusIndicator(page, selector) {
  const controls = page.locator(selector)
  const count = await controls.count()
  const failures = []
  for (let index = 0; index < count; index += 1) {
    const control = controls.nth(index)
    if (!(await control.isVisible().catch(() => false))) continue
    if (!(await control.isEnabled().catch(() => false))) continue
    await control.focus().catch(() => {})
    const indicator = await control.evaluate((element) => {
      const style = getComputedStyle(element)
      const outlineWidth = Number.parseFloat(style.outlineWidth || '0')
      return {
        hasShadow: style.boxShadow !== 'none' && style.boxShadow.trim() !== '',
        hasOutline: style.outlineStyle !== 'none' && outlineWidth >= 2,
        border: style.borderColor,
      }
    }).catch(() => null)
    if (indicator && !indicator.hasShadow && !indicator.hasOutline) {
      failures.push({ index, ...indicator })
    }
  }
  return { count, failures }
}

// 1) Keyboard-only sign-in on /login.
{
  const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
  const page = await context.newPage()
  await page.goto(`${baseURL}/login`, { waitUntil: 'networkidle' })
  const order = []
  for (let index = 0; index < 8; index += 1) {
    await page.keyboard.press('Tab')
    order.push(await page.evaluate(() => {
      const active = document.activeElement
      if (!(active instanceof HTMLElement)) return 'none'
      return active.id || active.getAttribute('aria-label') || active.textContent?.trim().slice(0, 40) || active.tagName
    }))
  }
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: /sign in/i }).focus()
  await page.keyboard.press('Enter')
  const reachedDashboard = await page.waitForURL(/\/dashboard/, { timeout: 45000 }).then(() => true).catch(() => false)
  report.keyboard.loginTabOrder = order
  report.keyboard.keyboardSignInReachedDashboard = reachedDashboard
  await context.close()
}

// 2) Focus visibility across critical surfaces.
{
  const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
  const page = await context.newPage()
  await page.goto(`${baseURL}/login`, { waitUntil: 'networkidle' })
  report.focus.push({ page: '/login', ...(await focusIndicator(page, 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled])')) })
  await signIn(page)
  for (const route of ['/dashboard', '/members', '/settings', '/profile']) {
    await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle' })
    report.focus.push({ page: route, ...(await focusIndicator(page, 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled])')) })
  }
  await context.close()
}

// 3) Target sizes at 375px (WCAG 2.2 AA 24px minimum for pointer targets).
{
  const context = await browser.newContext({ viewport: { width: 375, height: 812 } })
  const page = await context.newPage()
  await signIn(page)
  for (const route of ['/dashboard', '/members', '/settings', '/profile']) {
    await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle' })
    const small = await page.evaluate(() => {
      const failures = []
      const controls = document.querySelectorAll('button, select, input:not([type="hidden"]), [role="button"]')
      for (const element of controls) {
        if (!(element instanceof HTMLElement)) continue
        const style = getComputedStyle(element)
        if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') continue
        const rect = element.getBoundingClientRect()
        if (rect.width === 0 || rect.height === 0) continue
        if (rect.height < 24 || rect.width < 24) {
          failures.push({
            tag: element.tagName.toLowerCase(),
            label: (element.getAttribute('aria-label') || element.textContent || '').trim().slice(0, 30),
            width: Math.round(rect.width),
            height: Math.round(rect.height),
          })
        }
      }
      return failures.slice(0, 10)
    })
    report.targets.push({ page: route, small })
  }
  await context.close()
}

// 4) 200% zoom equivalent (CSS viewport halved) and reflow.
{
  const context = await browser.newContext({ viewport: { width: 960, height: 540 } })
  const page = await context.newPage()
  await signIn(page)
  for (const route of ['/login', '/dashboard', '/members', '/settings', '/profile']) {
    if (route === '/login') {
      await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle' })
    } else {
      await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle' })
    }
    const overflow = await page.evaluate(() => {
      const root = document.documentElement
      return { scrollWidth: root.scrollWidth, clientWidth: root.clientWidth, overflowPx: Math.max(0, root.scrollWidth - root.clientWidth) }
    })
    report.zoom.push({ page: route, viewport: '960x540 (desktop @200%)', ...overflow })
  }
  await context.close()
}

// 5) Mobile navigation by keyboard + focus return + reduced motion.
{
  const context = await browser.newContext({ viewport: { width: 375, height: 812 }, reducedMotion: 'reduce' })
  const page = await context.newPage()
  await signIn(page)
  const menu = page.getByRole('button', { name: 'Menu' })
  await menu.focus()
  await page.keyboard.press('Enter')
  await page.waitForTimeout(250)
  const opened = await page.locator('.sidebar-overlay').isVisible().catch(() => false)
  const expandedWhileOpen = await menu.getAttribute('aria-expanded')
  const focusInside = await page.evaluate(() => {
    const active = document.activeElement
    const aside = document.querySelector('aside')
    return Boolean(active && aside && aside.contains(active))
  })
  const transition = await page.locator('aside').first().evaluate((element) => getComputedStyle(element).transitionDuration)
  await page.keyboard.press('Escape')
  await page.waitForTimeout(250)
  const closed = await page.locator('.sidebar-overlay').count() === 0
  const focusReturned = await page.evaluate(() => document.activeElement?.getAttribute('aria-label') === 'Menu')
  const expandedAfterClose = await menu.getAttribute('aria-expanded')
  // A nav-link activation must also dismiss the drawer.
  await menu.click()
  await page.waitForTimeout(200)
  await page.locator('aside a').first().click()
  await page.waitForTimeout(200)
  const closedAfterNavigation = await page.locator('.sidebar-overlay').count() === 0
  report.mobileNav = {
    opened,
    expandedWhileOpen,
    focusInside,
    closed,
    focusReturned,
    expandedAfterClose,
    closedAfterNavigation,
    asideTransitionDuration: transition,
  }
  await context.close()
}

// 6) No color-only status on representative surfaces. A status badge always
// carries its text label; colour is supplementary. Pages without status badges
// report nodeCount 0 rather than passing vacuously.
{
  const context = await browser.newContext({ viewport: { width: 1920, height: 1080 } })
  const page = await context.newPage()
  await signIn(page)
  for (const [route, selector] of [['/admins', 'td span.rounded-pill']]) {
    await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle' })
    const result = await page.evaluate((sel) => {
      const nodes = [...document.querySelectorAll(sel)]
      return {
        nodeCount: nodes.length,
        everyStatusHasText: nodes.every((node) => (node.textContent || '').trim().length > 0),
      }
    }, selector)
    report.colorOnly.push({ page: route, selector, ...result })
  }
  await context.close()
}

await browser.close()
fs.writeFileSync(outFile, JSON.stringify(report, null, 2))
console.log(JSON.stringify(report, null, 2))
console.log(`WROTE ${outFile}`)
