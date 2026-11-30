import crypto from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB_DIR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const ENV_PATH = path.join(WEB_DIR, '.env.e2e')
const DEFAULT_AUTH_API_URL = 'http://127.0.0.1:81'
const DEFAULT_API_URL = 'http://127.0.0.1:82'

// Non-production canonical seed identity from src/api/auth/.../canonical-baseline.json.
// Used only for the first local bootstrap; CI must inject explicit secrets.
const LOCAL_BOOTSTRAP = { username: 'super-admin', password: 'super-admin' }

// Deterministic, reusable fixtures. The admin and both assignees are linked
// members of the same known parent church so the scoped member search in the
// assignment modal can find them.
const FIXTURE = {
  rootChurchName: 'E2E-ROOT-CHURCH',
  parentChurchName: 'E2E-PARENT-CHURCH',
  admin: {
    username: '090000000001',
    firstName: 'E2E',
    lastName: 'Admin',
    emailAddress: 'e2e-admin@example.test',
  },
  assignees: {
    A: {
      username: '090000000002',
      firstName: 'E2E',
      lastName: 'Assignee A',
      emailAddress: 'e2e-assignee-a@example.test',
    },
    B: {
      username: '090000000003',
      firstName: 'E2E',
      lastName: 'Assignee B',
      emailAddress: 'e2e-assignee-b@example.test',
    },
  },
}

let AUTH_API_URL = DEFAULT_AUTH_API_URL
let API_URL = DEFAULT_API_URL

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const escapeRegExp = (value) => value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
const displayName = (member) => `${member.firstName} ${member.lastName}`

export function parseEnvFile(text) {
  const entries = new Map()
  for (const rawLine of String(text ?? '').split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line || line.startsWith('#')) continue
    const separator = line.indexOf('=')
    if (separator === -1) continue
    const key = line.slice(0, separator).trim().replace(/^export\s+/, '')
    if (!key) continue
    const value = line.slice(separator + 1).trim().replace(/^['"]|['"]$/g, '')
    entries.set(key, value)
  }
  return entries
}

export function loadEnvFile(filePath = ENV_PATH) {
  if (!fs.existsSync(filePath)) return new Map()
  return parseEnvFile(fs.readFileSync(filePath, 'utf8'))
}

function nonBlank(value) {
  return typeof value === 'string' && value.trim() !== '' ? value.trim() : undefined
}

export function resolveEnvValue(key, defaultValue, env = process.env, fileEnv = new Map()) {
  const fromEnv = nonBlank(env?.[key])
  if (fromEnv) return fromEnv
  const fromFile = nonBlank(fileEnv instanceof Map ? fileEnv.get(key) : fileEnv?.[key])
  if (fromFile) return fromFile
  return defaultValue
}

export function resolveEndpoints(fileEnv = new Map(), env = process.env) {
  return {
    authApiUrl: resolveEnvValue('E2E_AUTH_API_URL', DEFAULT_AUTH_API_URL, env, fileEnv),
    apiUrl: resolveEnvValue('E2E_API_URL', DEFAULT_API_URL, env, fileEnv),
  }
}

export function withEnvValues(existingText, values) {
  const entries = values instanceof Map ? [...values.entries()] : Object.entries(values ?? {})
  const keys = entries.map(([key]) => key)
  const replaceable = keys.length
    ? new RegExp(`^\\s*(?:export\\s+)?(?:${keys.map(escapeRegExp).join('|')})\\s*=`, 'i')
    : null
  const keptLines = String(existingText ?? '')
    .split(/\r?\n/)
    .filter((line) => !(replaceable && replaceable.test(line)))
    .join('\n')
    .trimEnd()
  const prefix = keptLines ? `${keptLines}\n` : ''
  return [
    prefix,
    ...entries.map(([key, value]) => `${key}=${JSON.stringify(String(value))}\n`),
  ].join('')
}

export function withGeneratedCredentials(existingText, username, password) {
  return withEnvValues(existingText, {
    PROFILE_E2E_USERNAME: username,
    PROFILE_E2E_PASSWORD: password,
  })
}

export function fixtureEnvValues({
  adminUsername,
  adminPassword,
  adminUserId,
  rootChurchId,
  parentChurchId,
  parentChurchName,
  assignees,
}) {
  return {
    PROFILE_E2E_USERNAME: adminUsername,
    PROFILE_E2E_PASSWORD: adminPassword,
    E2E_ADMIN_USER_ID: String(adminUserId),
    E2E_ROOT_CHURCH_ID: String(rootChurchId),
    E2E_PARENT_CHURCH_ID: String(parentChurchId),
    E2E_PARENT_CHURCH_NAME: parentChurchName,
    E2E_ASSIGNEE_A_USER_ID: String(assignees.A.userId),
    E2E_ASSIGNEE_A_MEMBER_ID: String(assignees.A.memberId),
    E2E_ASSIGNEE_A_USERNAME: assignees.A.username,
    E2E_ASSIGNEE_A_DISPLAY_NAME: assignees.A.displayName,
    E2E_ASSIGNEE_B_USER_ID: String(assignees.B.userId),
    E2E_ASSIGNEE_B_MEMBER_ID: String(assignees.B.memberId),
    E2E_ASSIGNEE_B_USERNAME: assignees.B.username,
    E2E_ASSIGNEE_B_DISPLAY_NAME: assignees.B.displayName,
  }
}

export function generateUsername() {
  const digits = Array.from(crypto.randomBytes(11), (byte) => String(byte % 10)).join('')
  return `0${digits}`
}

export function generatePassword() {
  return crypto.randomBytes(24).toString('base64url')
}

async function apiRequest(url, { method = 'GET', headers = {}, body, timeoutMs = 10000 } = {}) {
  const controller = new AbortController()
  const timeout = setTimeout(() => controller.abort(), timeoutMs)
  try {
    const response = await fetch(url, {
      method,
      headers,
      body,
      signal: controller.signal,
    })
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
  } catch (error) {
    return { ok: false, status: 0, body: null, text: String(error) }
  } finally {
    clearTimeout(timeout)
  }
}

function assertOk(result, label) {
  if (result.ok) return result
  throw new Error(`${label} failed (${result.status}): ${result.text.slice(0, 300)}`)
}

function bodyData(result) {
  return result.body?.data ?? result.body
}

function pageContent(result) {
  const body = bodyData(result)
  return Array.isArray(body) ? body : body?.content ?? []
}

async function waitForServices() {
  for (let attempt = 0; attempt < 30; attempt++) {
    const [auth, api] = await Promise.all([
      apiRequest(`${AUTH_API_URL}/actuator/health`, { timeoutMs: 3000 }),
      apiRequest(`${API_URL}/actuator/health`, { timeoutMs: 3000 }),
    ])
    // Actuator health requires authentication in this stack; any HTTP response
    // means the service is up. Credential validation happens on sign-in below.
    if (auth.status > 0 && api.status > 0) return
    await sleep(1000)
  }
  throw new Error(
    `Auth API (${AUTH_API_URL}) and API service (${API_URL}) are not ready. Start the stack with "docker compose up -d" from the repository root.`,
  )
}

function tokenFrom(body) {
  return (
    body?.accessToken ||
    body?.token ||
    body?.data?.accessToken ||
    body?.data?.token ||
    body?.result?.accessToken ||
    body?.result?.token
  )
}

async function signIn(username, password) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/auth/sign-in`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  assertOk(result, `Sign-in for ${username}`)
  const token = tokenFrom(result.body)
  if (!token) throw new Error(`Sign-in for ${username} returned no access token`)
  return token
}

function usableLocalValue(value) {
  return Boolean(value) && !/your-e2e|TEST-ONLY|\.\.\./i.test(value)
}

function bootstrapCredentials() {
  const envUsername = process.env.NKST_E2E_BOOTSTRAP_USERNAME?.trim()
  const envPassword = process.env.NKST_E2E_BOOTSTRAP_PASSWORD
  if (envUsername && envPassword) return { username: envUsername, password: envPassword }

  if (process.env.CI) {
    throw new Error(
      'CI must set NKST_E2E_BOOTSTRAP_USERNAME and NKST_E2E_BOOTSTRAP_PASSWORD from the secret store (or set PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD directly).',
    )
  }
  return LOCAL_BOOTSTRAP
}

async function listAll(token, endpoint) {
  const items = []
  for (let page = 0; page < 100; page++) {
    const separator = endpoint.includes('?') ? '&' : '?'
    const result = await apiRequest(`${API_URL}${endpoint}${separator}page=${page}&size=100`, {
      headers: { authorization: `Bearer ${token}` },
    })
    assertOk(result, `List ${endpoint}`)
    const content = pageContent(result)
    items.push(...content)
    const body = bodyData(result)
    if (body?.last === true || content.length === 0) break
  }
  return items
}

async function ensureChurch(token, fixture) {
  if (fixture.expectedId) {
    const existingById = await apiRequest(`${API_URL}/api/v1/churches/${fixture.expectedId}`, {
      headers: { authorization: `Bearer ${token}` },
    })
    if (existingById.ok) {
      const church = bodyData(existingById)
      if (String(church?.name ?? '').toUpperCase() === fixture.name.toUpperCase()) {
        return church.id
      }
    }
  }

  const churches = await listAll(token, '/api/v1/churches')
  const existing = churches.find((church) => {
    if (String(church?.name ?? '').toUpperCase() !== fixture.name.toUpperCase()) return false
    const parentId = church?.parentChurch?.id ?? church?.parentChurchId
    if (fixture.parentChurchId == null) return parentId == null
    return Number(parentId) === Number(fixture.parentChurchId)
  })
  if (existing?.id) return existing.id

  const created = await apiRequest(`${API_URL}/api/v1/churches`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({
      name: fixture.name,
      address: fixture.address,
      parentChurchId: fixture.parentChurchId ?? null,
      status: 'ACTIVE',
    }),
  })
  assertOk(created, `Create church ${fixture.name}`)
  const church = bodyData(created)
  if (!church?.id) throw new Error(`Create church ${fixture.name} succeeded without an id`)
  return church.id
}

async function waitForLinkedUserId(memberId, token) {
  for (let attempt = 0; attempt < 30; attempt++) {
    const result = await apiRequest(`${API_URL}/api/v1/members/${memberId}`, {
      headers: { authorization: `Bearer ${token}` },
    })
    if (result.ok) {
      const member = bodyData(result)
      if (member?.userId != null) return member.userId
    }
    await sleep(500)
  }
  throw new Error(`Member ${memberId} was not linked to an auth user. Check Kafka connectivity.`)
}

async function ensureMember(token, churchId, member) {
  const members = await listAll(token, '/api/v1/members')
  const existing = members.find((item) =>
    item?.tel === member.username ||
    String(item?.emailAddress ?? '').toLowerCase() === member.emailAddress.toLowerCase(),
  )

  let memberId
  if (existing?.id) {
    const existingChurchId = existing.churchId ?? existing.church?.id
    if (existingChurchId != null && Number(existingChurchId) !== Number(churchId)) {
      throw new Error(
        `E2E member ${member.username} belongs to church ${existingChurchId}; expected the known parent church ${churchId}.`,
      )
    }
    memberId = existing.id
  } else {
    const created = await apiRequest(`${API_URL}/api/v1/members`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
      body: JSON.stringify({
        tel: member.username,
        firstName: member.firstName,
        middleName: '',
        lastName: member.lastName,
        gender: 'MALE',
        emailAddress: member.emailAddress,
        churchId,
        isBaptised: false,
        isAdmin: false,
      }),
    })
    assertOk(created, `Create E2E member ${member.username}`)
    const createdMember = bodyData(created)
    if (!createdMember?.id) throw new Error(`Create E2E member ${member.username} succeeded without an id`)
    memberId = createdMember.id
  }

  const userId = existing?.userId != null
    ? existing.userId
    : await waitForLinkedUserId(memberId, token)
  return { memberId, userId }
}

async function obtainStepUpToken(token, password) {
  const stepUp = await apiRequest(`${AUTH_API_URL}/api/v1/auth/step-up`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({ password }),
  })
  assertOk(stepUp, 'Step-up verification')
  const stepUpToken = stepUp.body?.stepUpToken ?? stepUp.body?.data?.stepUpToken
  if (!stepUpToken) throw new Error('Step-up verification returned no stepUpToken')
  return stepUpToken
}

async function rotatePassword(username, initialPassword, nextPassword) {
  const initialToken = await signIn(username, initialPassword)
  const stepUpToken = await obtainStepUpToken(initialToken, initialPassword)

  const change = await apiRequest(`${AUTH_API_URL}/api/v1/profile/change-password`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${initialToken}` },
    body: JSON.stringify({
      currentPassword: initialPassword,
      newPassword: nextPassword,
      stepUpToken,
    }),
  })
  assertOk(change, 'Rotate generated E2E password')
}

async function grantSuperAdmin(token, userId, stepUpToken) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/users/${userId}/roles/SUPER_ADMIN`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({ stepUpToken }),
  })
  assertOk(result, `Grant SUPER_ADMIN to user ${userId}`)
}

async function hasSuperAdminRole(token, userId) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/users/${userId}`, {
    headers: { authorization: `Bearer ${token}` },
  })
  if (!result.ok) return null
  const user = bodyData(result)
  const roles = Array.isArray(user?.roles) ? user.roles : []
  return roles.some((role) => (typeof role === 'string' ? role : role?.name) === 'SUPER_ADMIN')
}

async function main() {
  const shellUsername = process.env.PROFILE_E2E_USERNAME?.trim()
  const shellPassword = process.env.PROFILE_E2E_PASSWORD?.trim()
  if (shellUsername && shellPassword) {
    console.log('prepare:e2e: using credentials from the environment; skipping provisioning.')
    return
  }

  // Load .env.e2e before resolving any endpoint so file-based settings are
  // available to the provisioning flow. Shell environment always wins.
  const existingText = fs.existsSync(ENV_PATH) ? fs.readFileSync(ENV_PATH, 'utf8') : ''
  const localEnv = parseEnvFile(existingText)
  const endpoints = resolveEndpoints(localEnv, process.env)
  AUTH_API_URL = endpoints.authApiUrl
  API_URL = endpoints.apiUrl

  const bootstrap = bootstrapCredentials()
  await waitForServices()
  const bootstrapToken = await signIn(bootstrap.username, bootstrap.password)
  // Repeat grants to a secondary super admin require step-up from the actor.
  const bootstrapStepUpToken = await obtainStepUpToken(bootstrapToken, bootstrap.password)

  const rootChurchId = await ensureChurch(bootstrapToken, {
    name: FIXTURE.rootChurchName,
    address: 'E2E Root Address',
    parentChurchId: null,
    expectedId: localEnv.get('E2E_ROOT_CHURCH_ID'),
  })
  const parentChurchId = await ensureChurch(bootstrapToken, {
    name: FIXTURE.parentChurchName,
    address: 'E2E Parent Address',
    parentChurchId: rootChurchId,
    expectedId: localEnv.get('E2E_PARENT_CHURCH_ID'),
  })

  const admin = await ensureMember(bootstrapToken, parentChurchId, FIXTURE.admin)
  const assigneeA = await ensureMember(bootstrapToken, parentChurchId, FIXTURE.assignees.A)
  const assigneeB = await ensureMember(bootstrapToken, parentChurchId, FIXTURE.assignees.B)

  // Rotate and verify the generated password BEFORE granting SUPER_ADMIN.
  const storedUsername = localEnv.get('PROFILE_E2E_USERNAME')?.trim()
  const storedPassword = localEnv.get('PROFILE_E2E_PASSWORD')
  const currentPassword = storedUsername === FIXTURE.admin.username && usableLocalValue(storedPassword)
    ? storedPassword
    : FIXTURE.admin.username
  const nextPassword = generatePassword()
  await rotatePassword(FIXTURE.admin.username, currentPassword, nextPassword)
  await signIn(FIXTURE.admin.username, nextPassword)

  await grantSuperAdmin(bootstrapToken, admin.userId, bootstrapStepUpToken)
  const confirmed = await hasSuperAdminRole(bootstrapToken, admin.userId)
  if (confirmed === false) {
    console.warn('prepare:e2e: SUPER_ADMIN grant returned success but role lookup did not confirm it.')
  }

  const values = fixtureEnvValues({
    adminUsername: FIXTURE.admin.username,
    adminPassword: nextPassword,
    adminUserId: admin.userId,
    rootChurchId,
    parentChurchId,
    parentChurchName: FIXTURE.parentChurchName,
    assignees: {
      A: {
        userId: assigneeA.userId,
        memberId: assigneeA.memberId,
        username: FIXTURE.assignees.A.username,
        displayName: displayName(FIXTURE.assignees.A),
      },
      B: {
        userId: assigneeB.userId,
        memberId: assigneeB.memberId,
        username: FIXTURE.assignees.B.username,
        displayName: displayName(FIXTURE.assignees.B),
      },
    },
  })

  fs.writeFileSync(ENV_PATH, withEnvValues(existingText, values), { mode: 0o600 })
  fs.chmodSync(ENV_PATH, 0o600)
  console.log(
    `prepare:e2e: ensured parent church ${parentChurchId}, linked users ${assigneeA.userId}/${assigneeB.userId}, ` +
      `rotated+verified password before SUPER_ADMIN grant for user ${admin.userId}; wrote ${ENV_PATH}`,
  )
}

const invokedPath = process.argv[1] ? path.resolve(process.argv[1]) : ''
if (invokedPath === fileURLToPath(import.meta.url)) {
  main().catch((error) => {
    console.error(`prepare:e2e failed: ${error.message}`)
    process.exit(1)
  })
}
