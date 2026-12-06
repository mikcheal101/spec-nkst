/**
 * Pre-migration screenshot capture for T002.
 *
 * Serves the pre-migration frontend (git worktree at HEAD) on :5174 and captures
 * all 27 route entries at 1920/768/375 into evidence/before/<route-slug>/<width>.png.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://127.0.0.1:5174 node capture-before-screenshots.mjs
 */
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://127.0.0.1:5174'
const evidenceRoot = path.resolve(webRoot, '../../specs/014-web-tailwind-migration/evidence/before')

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

if (!username || !password) {
  throw new Error('PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD missing; run npm run prepare:e2e first')
}

const viewports = [
  { width: 1920, height: 1080 },
  { width: 768, height: 1024 },
  { width: 375, height: 812 },
]

/** All 27 route entries from evidence/route-inventory.md. */
const routes = [
  { slug: 'root', route: '/', auth: false },
  { slug: 'login', route: '/login', auth: false },
  { slug: 'forgot-password', route: '/forgot-password', auth: false },
  { slug: 'reset-password', route: '/reset-password', auth: false },
  { slug: 'first-login', route: '/first-login', auth: true },
  { slug: 'onboarding', route: '/onboarding', auth: true },
  { slug: 'dashboard', route: '/dashboard', auth: true },
  { slug: 'search', route: '/search?q=e2e', auth: true },
  { slug: 'members', route: '/members', auth: true },
  { slug: 'admins', route: '/admins', auth: true },
  { slug: 'announcements', route: '/announcements', auth: true },
  { slug: 'contributions', route: '/contributions', auth: true },
  { slug: 'churches', route: '/churches', auth: true },
  { slug: 'churches-detail', route: `/churches/${churchId}`, auth: true },
  { slug: 'pastors', route: '/pastors', auth: true },
  { slug: 'pastors-detail', route: `/pastors/${memberId}`, auth: true },
  { slug: 'elders', route: '/elders', auth: true },
  { slug: 'elders-detail', route: `/elders/${memberId}`, auth: true },
  { slug: 'deacons', route: '/deacons', auth: true },
  { slug: 'deacons-detail', route: `/deacons/${memberId}`, auth: true },
  { slug: 'members-by-user', route: '/members/by-user/3', auth: true },
  { slug: 'member-detail', route: `/members/${memberId}`, auth: true },
  { slug: 'projects', route: '/projects', auth: true },
  { slug: 'notifications', route: '/notifications', auth: true },
  { slug: 'settings', route: '/settings', auth: true },
  { slug: 'profile', route: '/profile', auth: true },
  { slug: 'not-found', route: '/this-route-does-not-exist', auth: false },
]

const browser = await chromium.launch({ headless: true })
const written = []

async function signIn(page) {
  await page.goto(`${baseURL}/login`, { waitUntil: 'domcontentloaded' })
  await page.getByLabel('Username').fill(username)
  await page.getByLabel('Password').fill(password)
  await page.getByRole('button', { name: 'Sign In' }).click()
  await page.waitForURL(/\/dashboard/, { timeout: 45000 })
  await page.waitForLoadState('networkidle').catch(() => {})
}

for (const viewport of viewports) {
  const publicContext = await browser.newContext({ viewport })
  const publicPage = await publicContext.newPage()
  for (const item of routes.filter((r) => !r.auth)) {
    const outDir = path.join(evidenceRoot, item.slug)
    fs.mkdirSync(outDir, { recursive: true })
    await publicPage
      .goto(`${baseURL}${item.route}`, { waitUntil: 'networkidle', timeout: 45000 })
      .catch(() => {})
    await publicPage.waitForTimeout(400)
    const file = path.join(outDir, `${viewport.width}.png`)
    await publicPage.screenshot({ path: file, fullPage: true })
    written.push(file)
  }
  await publicContext.close()

  const authContext = await browser.newContext({ viewport })
  const authPage = await authContext.newPage()
  await signIn(authPage)
  for (const item of routes.filter((r) => r.auth)) {
    const outDir = path.join(evidenceRoot, item.slug)
    fs.mkdirSync(outDir, { recursive: true })
    await authPage
      .goto(`${baseURL}${item.route}`, { waitUntil: 'networkidle', timeout: 45000 })
      .catch(() => {})
    await authPage.waitForTimeout(400)
    const file = path.join(outDir, `${viewport.width}.png`)
    await authPage.screenshot({ path: file, fullPage: true })
    written.push(file)
  }
  await authContext.close()
}

await browser.close()
console.log(`wrote ${written.length} screenshots under ${evidenceRoot}`)
