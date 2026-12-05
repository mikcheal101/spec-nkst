#!/usr/bin/env node
/**
 * T080/T110 — live cross-stack verification for 013.
 *
 * Seeds a disjoint hierarchy through the public APIs, signs in as a real scoped church
 * administrator, and records the status/code and before/after state for every quickstart
 * scenario that can be exercised without a browser. The result is written to
 * `specs/013-church-admin-member-scoping/live-evidence.json`.
 */
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'

const WEB_DIR = path.resolve(path.dirname(new URL(import.meta.url).pathname), '..')
const REPO_ROOT = path.resolve(WEB_DIR, '..', '..')
const ENV_PATH = path.join(WEB_DIR, '.env.e2e')
const EVIDENCE_PATH = path.join(REPO_ROOT, 'specs', '013-church-admin-member-scoping', 'live-evidence.json')
const AUTH = process.env.AUTH_API_URL ?? 'http://127.0.0.1:81'
const API = process.env.API_URL ?? 'http://127.0.0.1:82'

function loadEnv(file) {
  const map = new Map()
  if (!fs.existsSync(file)) return map
  for (const line of fs.readFileSync(file, 'utf8').split(/\r?\n/)) {
    const trimmed = line.trim()
    if (!trimmed || trimmed.startsWith('#')) continue
    const eq = trimmed.indexOf('=')
    if (eq < 0) continue
    map.set(trimmed.slice(0, eq).trim(), trimmed.slice(eq + 1).trim().replace(/^['"]|['"]$/g, ''))
  }
  return map
}

const env = loadEnv(ENV_PATH)
const SUPER_USER = process.env.PROFILE_E2E_USERNAME ?? env.get('PROFILE_E2E_USERNAME')
const SUPER_PASS = process.env.PROFILE_E2E_PASSWORD ?? env.get('PROFILE_E2E_PASSWORD')
if (!SUPER_USER || !SUPER_PASS) throw new Error('PROFILE_E2E_USERNAME/PASSWORD missing; run npm run prepare:e2e')

const prefix = `LIVE013 ${Date.now().toString(36)}`
const suffix = () => crypto.randomBytes(3).toString('hex')
const phone = () => `090${String(crypto.randomInt(0, 100_000_000)).padStart(8, '0')}`
const evidence = { generatedAt: new Date().toISOString(), prefix, checks: [] }

function record(name, expected, actual, extra = {}) {
  const ok = JSON.stringify(expected) === JSON.stringify(actual)
  evidence.checks.push({ name, ok, expected, actual, ...extra })
  console.log(`${ok ? 'PASS' : 'FAIL'} ${name} expected=${JSON.stringify(expected)} actual=${JSON.stringify(actual)}`)
  if (!ok) throw new Error(`Live check failed: ${name}`)
}

async function request(base, endpoint, { method = 'GET', token, body } = {}) {
  const response = await fetch(`${base}${endpoint}`, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await response.text()
  let json = null
  try { json = text ? JSON.parse(text) : null } catch { /* non-json */ }
  return { status: response.status, body: json, text }
}

const data = (result) => result.body?.data ?? result.body
const total = (result) => result.body?.page?.totalElements ?? result.body?.totalElements ?? 0

async function signIn(username, password) {
  const result = await request(AUTH, '/api/v1/auth/sign-in', { method: 'POST', body: { username, password } })
  if (result.status >= 300) throw new Error(`sign-in ${username} failed: ${result.status} ${result.text}`)
  const token = result.body?.accessToken ?? result.body?.data?.accessToken ?? result.body?.token
  if (!token) throw new Error(`sign-in ${username} returned no token: ${result.text}`)
  return { token, body: result.body }
}

async function stepUp(token, password) {
  const result = await request(AUTH, '/api/v1/auth/step-up', { method: 'POST', token, body: { password } })
  const stepUpToken = result.body?.stepUpToken ?? result.body?.data?.stepUpToken
  if (!stepUpToken) throw new Error(`step-up failed: ${result.status} ${result.text}`)
  return stepUpToken
}

async function firstLogin(token, currentPassword, newPassword) {
  const result = await request(AUTH, '/api/v1/auth/first-login/change-password', {
    method: 'POST', token, body: { currentPassword, newPassword, confirmPassword: newPassword },
  })
  if (result.status >= 300) throw new Error(`first-login rotation failed: ${result.status} ${result.text}`)
}

async function completeProfile(token, profile) {
  const result = await request(AUTH, '/api/v1/auth/onboarding/profile', { method: 'PUT', token, body: profile })
  if (result.status >= 300) throw new Error(`onboarding profile failed: ${result.status} ${result.text}`)
}

async function createChurch(token, name, address, parentChurchId) {
  const result = await request(API, '/api/v1/churches', {
    method: 'POST', token, body: { name, address, parentChurchId },
  })
  if (result.status >= 300) throw new Error(`create church ${name}: ${result.status} ${result.text}`)
  return data(result).id
}

async function waitForUserId(token, memberId) {
  for (let attempt = 0; attempt < 40; attempt++) {
    const detail = await request(API, `/api/v1/members/${memberId}`, { token })
    const userId = data(detail)?.userId
    if (userId) return userId
    await new Promise((resolve) => setTimeout(resolve, 500))
  }
  throw new Error(`member ${memberId} never linked a user id`)
}

async function createMember(token, churchId, firstName, lastName, phone) {
  const result = await request(API, '/api/v1/members', {
    method: 'POST', token,
    body: {
      firstName, lastName, middleName: '', gender: 'MALE', tel: phone,
      emailAddress: `${firstName.toLowerCase()}-${phone}@live013.test`, address: '1 Live Way', isBaptised: false, churchId,
    },
  })
  if (result.status >= 300) throw new Error(`create member ${firstName}: ${result.status} ${result.text}`)
  return data(result)
}

function sameBody(left, right) {
  const normalize = (value) => String(value)
    .replace(/"message":"[^"]*"/g, '"message":""')
    .replace(/"timestamp":"[^"]*"/g, '"timestamp":""')
    .replace(/"path":"[^"]*"/g, '"path":""')
    .replace(/"correlationId":"[^"]*"/g, '"correlationId":""')
  return normalize(left) === normalize(right)
}

async function main() {
  const superSession = await signIn(SUPER_USER, SUPER_PASS)
  const superToken = superSession.token
  const superStepUp = await stepUp(superToken, SUPER_PASS)

  const a = await createChurch(superToken, `${prefix} A`, '1 Live A Way')
  const a1 = await createChurch(superToken, `${prefix} A1`, '2 Live A Way', a)
  const a1a = await createChurch(superToken, `${prefix} A1a`, '3 Live A Way', a1)
  const b = await createChurch(superToken, `${prefix} B`, '4 Live B Way')

  const bOnlyLast = `ZuluBOnly${suffix()}`
  const bMember = await createMember(superToken, b, 'Peer', bOnlyLast, phone())
  const a1aOne = await createMember(superToken, a1a, 'Grace', `A1a${suffix()}`, phone())
  const a1aTwo = await createMember(superToken, a1a, 'Hope', `A1a${suffix()}`, phone())
  const aMember = await createMember(superToken, a, 'Elder', `Holder${suffix()}`, phone())

  // Scoped administrator: real member + real credential rotation + real CHURCH_ADMIN role.
  const adminPhone = phone()
  const admin = await createMember(superToken, a, 'Scoped', `Admin${suffix()}`, adminPhone)
  const adminUserId = await waitForUserId(superToken, admin.id)
  const temporary = admin.credential?.temporaryPassword
  if (!temporary) throw new Error('scoped admin member was created without a one-time credential')
  const adminUsername = admin.credential?.username ?? adminPhone
  const initial = await signIn(adminUsername, temporary)
  const adminPassword = `Live!${crypto.randomBytes(9).toString('base64url')}9a`
  await firstLogin(initial.token, temporary, adminPassword)
  let adminSession = await signIn(adminUsername, adminPassword)
  await completeProfile(adminSession.token, {
    fullName: 'Scoped Live Admin',
    email: `scoped-${suffix()}@example.test`,
    phoneNumber: phone(),
  })
  adminSession = await signIn(adminUsername, adminPassword)
  const grant = await request(AUTH, `/api/v1/users/${adminUserId}/roles/CHURCH_ADMIN`, {
    method: 'POST', token: superToken, body: { stepUpToken: superStepUp },
  })
  if (grant.status >= 300) throw new Error(`grant CHURCH_ADMIN failed: ${grant.status} ${grant.text}`)
  adminSession = await signIn(adminUsername, adminPassword)
  const scope = await request(API, `/api/v1/users/${adminUserId}/church-scopes`, {
    method: 'POST', token: superToken, body: { churchId: a },
  })
  if (scope.status >= 300) throw new Error(`grant church scope failed: ${scope.status} ${scope.text}`)
  const adminToken = adminSession.token

  // Seed one deacon in each hierarchy through an independent actor.
  const deaconA = await request(API, '/api/v1/deacons', { method: 'POST', token: superToken, body: { memberId: aMember.id } })
  const deaconB = await request(API, '/api/v1/deacons', { method: 'POST', token: superToken, body: { memberId: bMember.id } })
  record('seed independent deacon in A', 201, deaconA.status)
  record('seed independent deacon in B', 201, deaconB.status)

  // 3.1 scoped list
  const list = await request(API, '/api/v1/members?page=0&size=100', { token: adminToken })
  const rows = data(list)?.content ?? []
  const churchIds = new Set(rows.map((row) => row.church?.id))
  record('list status', 200, list.status)
  record('list excludes peer church B', false, churchIds.has(b))
  record('list includes A1a member', true, rows.some((row) => row.id === a1aOne.id))
  record('list excludes the administrator own row', false, rows.some((row) => row.id === admin.id))

  // 3.2 scoped search
  const peerSearch = await request(API, `/api/v1/members/search?query=${encodeURIComponent(bOnlyLast)}&page=0&size=20`, { token: adminToken })
  record('peer-only search total', 0, total(peerSearch))
  const inScopeSearch = await request(API, `/api/v1/members/search?query=${encodeURIComponent('Grace')}&page=0&size=20`, { token: adminToken })
  record('in-scope search finds A1a member', true, total(inScopeSearch) > 0)

  // 3.3 non-disclosure for direct identifiers
  const outOfScopeId = await request(API, `/api/v1/members/${bMember.id}`, { token: adminToken })
  const missingId = await request(API, `/api/v1/members/999999999`, { token: adminToken })
  record('out-of-scope detail status', 404, outOfScopeId.status)
  record('missing detail status', 404, missingId.status)
  record('out-of-scope detail code', 'NOT_FOUND', outOfScopeId.body?.code)
  record('out-of-scope and missing bodies match', true, sameBody(outOfScopeId.text, missingId.text))
  const deprecatedOut = await request(API, `/api/v1/members/church-members/${b}/${bMember.id}`, { token: adminToken })
  const deprecatedMissing = await request(API, `/api/v1/members/church-members/${b}/999999999`, { token: adminToken })
  record('deprecated route out-of-scope status', 404, deprecatedOut.status)
  record('deprecated route bodies match', true, sameBody(deprecatedOut.text, deprecatedMissing.text))

  // directory projection (US5)
  const directoryOut = await request(API, `/api/v1/members/${bMember.id}/directory`, { token: adminToken })
  const directoryMissing = await request(API, `/api/v1/members/999999999/directory`, { token: adminToken })
  record('directory out-of-scope status', 404, directoryOut.status)
  record('directory bodies match', true, sameBody(directoryOut.text, directoryMissing.text))
  const directoryIn = await request(API, `/api/v1/members/${a1aOne.id}/directory`, { token: adminToken })
  record('directory in-scope status', 200, directoryIn.status)
  record('directory in-scope is readOnly', true, data(directoryIn)?.readOnly === true)
  record('directory in-scope hides userId', undefined, data(directoryIn)?.userId)

  // 3.7 deacon list scope + provenance
  const deacons = await request(API, '/api/v1/deacons?page=0&size=100', { token: adminToken })
  const deaconRows = data(deacons)?.content ?? []
  record('deacon list status', 200, deacons.status)
  record('deacon list excludes peer holder', false, deaconRows.some((row) => row.id === bMember.id))
  record('deacon list includes scoped holder', true, deaconRows.some((row) => row.id === aMember.id))
  const holder = deaconRows.find((row) => row.id === aMember.id)
  record('deacon list row carries provenance', true, holder?.roleAuditProvenance === 'VERIFIED')
  const peerDeacon = await request(API, `/api/v1/deacons/${bMember.id}`, { token: adminToken })
  const missingDeacon = await request(API, `/api/v1/deacons/999999999`, { token: adminToken })
  record('deacon detail out-of-scope status', 404, peerDeacon.status)
  record('deacon detail bodies match', true, sameBody(peerDeacon.text, missingDeacon.text))

  // US2 selector scope + out-of-scope create
  const selector = await request(API, `/api/v1/churches?page=0&size=200&search=${encodeURIComponent(prefix)}`, { token: adminToken })
  const selectorRows = data(selector)?.content ?? []
  const selectorIds = new Set(selectorRows.map((church) => church.id))
  record('selector excludes peer church', false, selectorIds.has(b))
  record('selector includes A1a', true, selectorIds.has(a1a))
  const forgedLast = `Forged${suffix()}`
  const forgedCreate = await request(API, '/api/v1/members', {
    method: 'POST', token: adminToken,
    body: { firstName: 'X', lastName: forgedLast, gender: 'MALE', isBaptised: false, tel: phone(),
      emailAddress: `forged-${suffix()}@live013.test`, address: '1 Live Way', churchId: b },
  })
  record('out-of-scope create status', 403, forgedCreate.status)
  record('out-of-scope create code', 'AUTHZ_FORBIDDEN', forgedCreate.body?.code)
  const afterForged = await request(API, `/api/v1/members/search?query=${encodeURIComponent(forgedLast)}&page=0&size=20`, { token: superToken })
  record('out-of-scope create wrote no row', 0, total(afterForged))

  // US3 self-role and US4 self-target
  const selfDeacon = await request(API, '/api/v1/deacons', { method: 'POST', token: adminToken, body: { memberId: admin.id } })
  record('self deacon status', 403, selfDeacon.status)
  record('self deacon code', 'SELF_ROLE_CHANGE_FORBIDDEN', selfDeacon.body?.code)
  const selfUpdate = await request(API, `/api/v1/members/${admin.id}`, {
    method: 'PUT', token: adminToken,
    body: { firstName: 'Nope', lastName: 'Nope', gender: 'MALE', churchId: a, isBaptised: false,
      tel: adminPhone },
  })
  record('self update status', 403, selfUpdate.status)
  record('self update code', 'SELF_TARGET_FORBIDDEN', selfUpdate.body?.code)
  const selfDelete = await request(API, `/api/v1/members/${admin.id}`, { method: 'DELETE', token: adminToken })
  record('self delete status', 403, selfDelete.status)
  const selfMakeAdmin = await request(API, `/api/v1/church-admin/${admin.id}`, { method: 'PUT', token: adminToken })
  record('self make-admin status', 403, selfMakeAdmin.status)
  const afterSelf = await request(API, `/api/v1/members/${admin.id}`, { token: superToken })
  record('self-target left the record unchanged', admin.firstName, data(afterSelf)?.firstName)

  // 3.6 dashboard scoped count
  const dashboard = await request(API, '/api/v1/dashboard/counters', { token: adminToken })
  const dashboardBody = data(dashboard)
  record('dashboard status', 200, dashboard.status)
  const dashboardMembers = dashboardBody?.members
  record('dashboard availability is available', 'AVAILABLE', dashboardBody?.availability?.members?.status)
  const globalDashboard = await request(API, '/api/v1/dashboard/counters', { token: superToken })
  const globalMembers = data(globalDashboard)?.members
  record('dashboard count is scoped and not global', true,
    typeof dashboardMembers === 'number' && typeof globalMembers === 'number' && dashboardMembers < globalMembers)
  evidence.dashboard = { scoped: dashboardBody, globalMembers }

  // 3.4 scope change: move A1a under B, then the next request must drop it.
  const move = await request(API, `/api/v1/churches/${a1a}`, {
    method: 'PUT', token: superToken, body: { name: `${prefix} A1a`, address: '3 Live A Way', parentChurchId: b },
  })
  record('move A1a status', 200, move.status)
  const afterMove = await request(API, '/api/v1/members?page=0&size=100', { token: adminToken })
  const afterMoveIds = new Set((data(afterMove)?.content ?? []).map((row) => row.id))
  record('scope change drops A1a member on the next request', false, afterMoveIds.has(a1aOne.id))

  // 3.5 no scope: removing the only scope yields an empty page.
  const removeScope = await request(API, `/api/v1/users/${adminUserId}/church-scopes/${a}`, {
    method: 'DELETE', token: superToken,
  })
  record('remove scope status', 204, removeScope.status)
  const noScope = await request(API, '/api/v1/members?page=0&size=100', { token: adminToken })
  record('no-scope list total', 0, total(noScope))

  evidence.seeded = {
    churches: { a, a1, a1a, b },
    members: { bMember: bMember.id, a1aOne: a1aOne.id, a1aTwo: a1aTwo.id, aMember: aMember.id, admin: admin.id },
    adminUserId,
  }
  fs.mkdirSync(path.dirname(EVIDENCE_PATH), { recursive: true })
  fs.writeFileSync(EVIDENCE_PATH, `${JSON.stringify(evidence, null, 2)}\n`)
  console.log(`LIVE013_EVIDENCE checks=${evidence.checks.length} failed=${evidence.checks.filter((c) => !c.ok).length} path=${EVIDENCE_PATH}`)
}

main().catch((error) => {
  console.error(error.stack ?? error.message)
  process.exitCode = 1
})
