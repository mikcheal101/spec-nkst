/**
 * Post-migration screenshot capture for US1–US4 (T036 / T045 / T059 / T069).
 *
 * Runs against the live compose stack (web on :3000), signs in with the
 * generated E2E super-admin, and captures each surface at 1920/768/375 into
 * evidence/after/<story>/<slug>-<width>.png.
 *
 * Usage:
 *   WEB_ROOT=$PWD BASE_URL=http://127.0.0.1:3000 node capture-after-screenshots.mjs
 */
import { createRequire } from 'node:module'
import fs from 'node:fs'
import path from 'node:path'

const webRoot = process.env.WEB_ROOT || process.cwd()
const require = createRequire(path.join(webRoot, 'package.json'))
const { chromium } = require('playwright')

const baseURL = process.env.BASE_URL || 'http://127.0.0.1:3000'
const evidenceRoot = path.resolve(webRoot, '../../specs/014-web-tailwind-migration/evidence/after')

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

const stories = [
  {
    dir: 'us1',
    auth: false,
    routes: [
      ['login', '/login'],
      ['forgot-password', '/forgot-password'],
      ['reset-password', '/reset-password'],
    ],
  },
  {
    dir: 'us2',
    auth: true,
    routes: [
      ['dashboard', '/dashboard'],
      ['dashboard-scrolled', '/dashboard#counters'],
    ],
  },
  {
    dir: 'us3',
    auth: true,
    routes: [
      ['members', '/members'],
      ['member-detail', `/members/${memberId}`],
      ['churches', '/churches'],
      ['church-detail', `/churches/${churchId}`],
      ['admins', '/admins'],
    ],
  },
  {
    dir: 'us4',
    auth: true,
    routes: [
      ['contributions', '/contributions'],
      ['announcements', '/announcements'],
      ['projects', '/projects'],
      ['notifications', '/notifications'],
      ['search', '/search?q=e2e'],
    ],
  },
  {
    dir: 'us5',
    auth: true,
    routes: [
      ['settings', '/settings'],
      ['profile', '/profile'],
    ],
  },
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
  for (const story of stories) {
    const outDir = path.join(evidenceRoot, story.dir)
    fs.mkdirSync(outDir, { recursive: true })
    const context = await browser.newContext({ viewport })
    const page = await context.newPage()
    if (story.auth) await signIn(page)
    for (const [slug, route] of story.routes) {
      await page.goto(`${baseURL}${route}`, { waitUntil: 'networkidle', timeout: 45000 }).catch(() => {})
      await page.waitForTimeout(500)
      const file = path.join(outDir, `${slug}-${viewport.width}.png`)
      await page.screenshot({ path: file, fullPage: true })
      written.push(file)
    }
    await context.close()
  }
}

await browser.close()
console.log(`wrote ${written.length} screenshots under ${evidenceRoot}`)
