#!/usr/bin/env node
/**
 * T142 — idempotent local/E2E loader for the T141 25-church scale fixture.
 *
 * Creates the same deterministic hierarchy the service-level fixture asserts:
 * one root parent, four regional parents, and twenty leaf sub-churches. Every
 * name contains `SCALE`, so a broad `scale` search in the church selector spans
 * more than one 20-item page while narrower terms still exercise address,
 * parent-name, and email matching.
 *
 * Safe to run repeatedly: churches are matched by canonical name + parent id and
 * only missing rows are created. The script never deletes or renames existing
 * churches because the E2E suite may attach members to them.
 *
 * Usage:
 *   npm run seed:churches:25
 *
 * Credentials/endpoints come from the gitignored `.env.e2e` (written by
 * `npm run prepare:e2e`) or real environment variables, which always win.
 */

import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { loadEnvFile, resolveEndpoints } from './prepare-e2e-auth.mjs'

const WEB_DIR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const ENV_PATH = path.join(WEB_DIR, '.env.e2e')

const ROOT_NAME = 'SCALE CENTRAL CHAPEL'

/** Root + regional parents, then twenty leaves (five per region). */
const FIXTURE = [
  {
    name: ROOT_NAME,
    address: '1 Scale Way',
    emailAddress: 'central@scale.test',
    telNumber: '0241000001',
    parentName: null,
  },
  ...['ONE', 'TWO', 'THREE', 'FOUR'].map((region, index) => ({
    name: `SCALE REGION ${region}`,
    address: `${index + 2} Scale ${['North', 'South', 'East', 'West'][index]} Road`,
    emailAddress: `region${index + 1}@scale.test`,
    telNumber: `024100000${index + 2}`,
    parentName: ROOT_NAME,
  })),
  ...['GRACE', 'HOPE', 'PEACE', 'JOY'].flatMap((group, groupIndex) =>
    Array.from({ length: 5 }, (_, leafIndex) => {
      const number = groupIndex * 5 + leafIndex + 6
      const region = ['ONE', 'TWO', 'THREE', 'FOUR'][groupIndex]
      const emailPrefix = { GRACE: 'grace', HOPE: 'hope', PEACE: 'peace', JOY: 'joy' }[group]
      return {
        name: `SCALE ${group} CHAPEL ${String(number).padStart(2, '0')}`,
        // Address 1007 is deliberately distinct so address-only search has a unique hit.
        address: number === 7 ? '7 Harbour View' : `${number} Scale Close`,
        emailAddress: `${emailPrefix}${String(number).padStart(2, '0')}@scale.test`,
        telNumber: `02410000${String(number).padStart(2, '0')}`,
        parentName: `SCALE REGION ${region}`,
      }
    }),
  ),
]

/** Canonical fixture rows in dependency order (parents before children). */
export function fixtureChurches() {
  return FIXTURE.map((church) => ({ ...church }))
}

function nonBlank(value) {
  return typeof value === 'string' && value.trim() !== '' ? value.trim() : undefined
}

async function apiRequest(url, { method = 'GET', headers = {}, body, timeoutMs = 15000 } = {}) {
  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), timeoutMs)
  try {
    const response = await fetch(url, { method, headers, body, signal: controller.signal })
    const text = await response.text()
    let parsed = null
    if (text) {
      try {
        parsed = JSON.parse(text)
      } catch {
        parsed = null
      }
    }
    return { ok: response.ok, status: response.status, body: parsed, text }
  } finally {
    clearTimeout(timeout)
  }
}

function bodyData(result) {
  return result.body?.data ?? result.body
}

function pageContent(result) {
  const body = bodyData(result)
  return Array.isArray(body) ? body : body?.content ?? []
}

function assertOk(result, label) {
  if (result.ok) return result
  throw new Error(`${label} failed (${result.status}): ${result.text.slice(0, 300)}`)
}

async function listAllChurches(token, apiUrl) {
  const churches = []
  for (let page = 0; page < 100; page++) {
    const result = await apiRequest(`${apiUrl}/api/v1/churches?page=${page}&size=100`, {
      headers: { authorization: `Bearer ${token}` },
    })
    assertOk(result, `List churches page ${page}`)
    const content = pageContent(result)
    churches.push(...content)
    if (content.length === 0) break
    const meta = result.body?.page ?? bodyData(result)
    if (meta?.last === true) break
    if (typeof meta?.totalPages === 'number' && page + 1 >= meta.totalPages) break
  }
  return churches
}

async function signIn(authUrl, username, password) {
  const result = await apiRequest(`${authUrl}/api/v1/auth/sign-in`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  assertOk(result, `Sign-in for ${username}`)
  const token =
    result.body?.accessToken ||
    result.body?.token ||
    result.body?.data?.accessToken ||
    result.body?.data?.token
  if (!token) throw new Error(`Sign-in for ${username} returned no access token`)
  return token
}

function parentIdOf(church) {
  return church?.parentChurch?.id ?? church?.parentChurchId ?? null
}

/**
 * Ensures all 25 fixture churches exist. Returns the created/existing rows and a
 * small summary suitable for logging or assertions.
 */
export async function seedChurches25({
  env = process.env,
  fileEnv = loadEnvFile(ENV_PATH),
  log = console.log,
} = {}) {
  const endpoints = resolveEndpoints(fileEnv, env)
  const username = nonBlank(env.PROFILE_E2E_USERNAME) ?? nonBlank(fileEnv.get('PROFILE_E2E_USERNAME'))
  const password = nonBlank(env.PROFILE_E2E_PASSWORD) ?? nonBlank(fileEnv.get('PROFILE_E2E_PASSWORD'))
  if (!username || !password) {
    throw new Error(
      'PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD are required. Run "npm run prepare:e2e" first ' +
        'or set them in the environment; this seeder never uses a fixed default credential.',
    )
  }

  const token = await signIn(endpoints.authApiUrl, username, password)
  const existing = await listAllChurches(token, endpoints.apiUrl)
  const byName = new Map(existing.map((church) => [String(church.name ?? '').toUpperCase(), church]))
  const resolved = new Map()
  const created = []
  const reused = []

  for (const fixture of FIXTURE) {
    const canonicalName = fixture.name.toUpperCase()
    const parentId = fixture.parentName ? resolved.get(fixture.parentName.toUpperCase())?.id : null
    if (fixture.parentName && !parentId) {
      throw new Error(`Parent church ${fixture.parentName} was not resolved before ${fixture.name}`)
    }

    const found = byName.get(canonicalName)
    if (found?.id) {
      const foundParentId = parentIdOf(found)
      if (fixture.parentName && Number(foundParentId) !== Number(parentId)) {
        throw new Error(
          `${fixture.name} already exists under parent ${foundParentId}, expected ${parentId}; ` +
            'refusing to rewrite an existing church hierarchy.',
        )
      }
      resolved.set(canonicalName, found)
      reused.push(found.name)
      continue
    }

    const response = await apiRequest(`${endpoints.apiUrl}/api/v1/churches`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
      body: JSON.stringify({
        name: fixture.name,
        address: fixture.address,
        emailAddress: fixture.emailAddress,
        telNumber: fixture.telNumber,
        parentChurchId: parentId ?? null,
        status: 'ACTIVE',
      }),
    })
    assertOk(response, `Create church ${fixture.name}`)
    const church = bodyData(response)
    if (!church?.id) throw new Error(`Create church ${fixture.name} succeeded without an id`)
    resolved.set(canonicalName, church)
    byName.set(canonicalName, church)
    created.push(church.name)
  }

  const summary = {
    total: FIXTURE.length,
    created: created.length,
    reused: reused.length,
    names: [...resolved.values()].map((church) => church.name),
  }
  log(
    `seed:churches:25: ${summary.total} fixture churches ready ` +
      `(${summary.created} created, ${summary.reused} reused) via ${endpoints.apiUrl}`,
  )
  return summary
}

const invokedPath = process.argv[1] ? path.resolve(process.argv[1]) : ''
if (invokedPath === fileURLToPath(import.meta.url)) {
  if (!fs.existsSync(ENV_PATH)) {
    console.warn(`seed:churches:25: ${ENV_PATH} does not exist; relying on environment variables.`)
  }
  seedChurches25().catch((error) => {
    console.error(`seed:churches:25 failed: ${error.message}`)
    process.exit(1)
  })
}
