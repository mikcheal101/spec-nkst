import crypto from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB_DIR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const ENV_PATH = path.join(WEB_DIR, '.env.e2e')
const DEFAULT_AUTH_API_URL = 'http://127.0.0.1:81'
const DEFAULT_API_URL = 'http://127.0.0.1:82'

// The canonical seeded root super-admin. There is no fixed default password: the generated
// credential is read from SEED_ADMIN_PASSWORD or the gitignored seed-output file and is rotated
// through the first-login endpoint before any administrative call.
const SEED_ADMIN_USERNAME = 'super-admin'
const DEFAULT_SEED_OUTPUT_PATH = path.resolve(
  WEB_DIR,
  '..',
  '..',
  'seed-output',
  'super-admin-temporary-password.txt',
)
const SEED_PROFILE = {
  fullName: 'NKST E2E Super Admin',
  email: 'e2e-super-admin@example.test',
  phoneNumber: '0240000000',
}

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

/**
 * Ordered candidate passwords for the seeded root super-admin: explicit environment, then the
 * persisted `.env.e2e` value, then the gitignored seed-output file written by the seeder. Never a
 * fixed default.
 */
export function seedAdminPasswordCandidates({
  env = process.env,
  fileEnv = new Map(),
  seedFilePath = DEFAULT_SEED_OUTPUT_PATH,
  fileSystem = fs,
} = {}) {
  const candidates = []
  const fromEnv = nonBlank(env?.SEED_ADMIN_PASSWORD)
  if (fromEnv) candidates.push(fromEnv)
  const fromFileEnv = nonBlank(fileEnv instanceof Map ? fileEnv.get('SEED_ADMIN_PASSWORD') : fileEnv?.SEED_ADMIN_PASSWORD)
  if (fromFileEnv) candidates.push(fromFileEnv)
  if (fileSystem.existsSync(seedFilePath)) {
    try {
      const fromSeedFile = nonBlank(fileSystem.readFileSync(seedFilePath, 'utf8'))
      if (fromSeedFile) candidates.push(fromSeedFile)
    } catch (error) {
      // The seeder writes this file owner-only and owned by the container's non-root user.
      // On Linux CI the bind-mounted file is therefore present but unreadable from the host;
      // an explicitly supplied SEED_ADMIN_PASSWORD above is still used. Any other I/O error
      // is a real failure and must surface.
      if (error?.code !== 'EACCES') throw error
    }
  }
  return [...new Set(candidates)]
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
  // Guarantee every character class the password policy enforces; the random base64url
  // suffix alone can omit a digit, uppercase letter, or symbol.
  return `Aa1!${crypto.randomBytes(21).toString('base64url')}`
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

function securityStateFrom(body) {
  return body?.securityState ?? body?.data?.securityState ?? null
}

async function signInSession(username, password) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/auth/sign-in`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  assertOk(result, `Sign-in for ${username}`)
  const token = tokenFrom(result.body)
  if (!token) throw new Error(`Sign-in for ${username} returned no access token`)
  return { token, securityState: securityStateFrom(result.body) }
}

async function signIn(username, password) {
  const session = await signInSession(username, password)
  return session.token
}

function usableLocalValue(value) {
  return Boolean(value) && !/your-e2e|TEST-ONLY|\.\.\./i.test(value)
}

async function firstLoginChangePassword(token, currentPassword, nextPassword) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/auth/first-login/change-password`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({
      currentPassword,
      newPassword: nextPassword,
      confirmPassword: nextPassword,
    }),
  })
  assertOk(result, 'First-login credential rotation')
}

async function readOnboardingStatus(token) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/auth/onboarding/status`, {
    headers: { authorization: `Bearer ${token}` },
  })
  assertOk(result, 'Seeded super-admin onboarding status')
  return bodyData(result)
}

/**
 * Sign in with the generated seed credential and finish the mandatory onboarding (rotation and
 * profile) so the operator token can reach administrative routes. The rotated password is returned
 * so it can be persisted for later runs.
 */
async function completeSeedAdminOnboarding(candidates) {
  if (!candidates.length) {
    throw new Error(
      'SEED_ADMIN_PASSWORD is required. Read the generated credential from the gitignored ' +
        'seed-output/super-admin-temporary-password.txt (or set SEED_ADMIN_PASSWORD); there is no fixed default.',
    )
  }

  let lastError
  for (const seedPassword of candidates) {
    let password = seedPassword
    let session
    try {
      session = await signInSession(SEED_ADMIN_USERNAME, password)
    } catch (error) {
      lastError = error
      continue
    }

    if (session.securityState?.mustChangePassword) {
      const nextPassword = generatePassword()
      await firstLoginChangePassword(session.token, password, nextPassword)
      password = nextPassword
      session = await signInSession(SEED_ADMIN_USERNAME, password)
    }

    const status = await readOnboardingStatus(session.token)
    if (status?.profileRequired || status?.onboardingRequired) {
      const updated = await apiRequest(`${AUTH_API_URL}/api/v1/auth/onboarding/profile`, {
        method: 'PUT',
        headers: { 'content-type': 'application/json', authorization: `Bearer ${session.token}` },
        body: JSON.stringify(SEED_PROFILE),
      })
      assertOk(updated, 'Complete seeded super-admin onboarding profile')
      // Completing the required profile bumps credential_state_version, and AuthTokenFilter
      // rejects a token whose credential epoch no longer matches (AUTH_TOKEN_STALE). Re-issue
      // the session before any later provisioning call.
      session = await signInSession(SEED_ADMIN_USERNAME, password)
    }

    return { token: session.token, password }
  }

  throw lastError ?? new Error('Unable to sign in the seeded super-admin with the available credentials')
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

async function resetCredential(token, userId, stepUpToken) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/users/${userId}/credential/reset`, {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify(stepUpToken ? { stepUpToken } : {}),
  })
  assertOk(result, `Reset credential for user ${userId}`)
  const body = bodyData(result)
  const temporaryPassword = body?.temporaryPassword ?? body?.credential?.temporaryPassword
  if (!temporaryPassword) {
    throw new Error(`Reset credential for user ${userId} returned no temporary password`)
  }
  return temporaryPassword
}

async function rotateGeneratedCredential(username, generatedPassword, nextPassword) {
  const initialToken = await signIn(username, generatedPassword)
  await firstLoginChangePassword(initialToken, generatedPassword, nextPassword ?? generatePassword())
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

  await waitForServices()
  const seedCandidates = seedAdminPasswordCandidates({ env: process.env, fileEnv: localEnv })
  const seedSession = await completeSeedAdminOnboarding(seedCandidates)
  const bootstrapToken = seedSession.token
  const seedAdminPassword = seedSession.password
  // Repeat grants to a secondary super admin require step-up from the actor.
  const bootstrapStepUpToken = await obtainStepUpToken(bootstrapToken, seedAdminPassword)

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

  // Issue a fresh one-time credential and rotate it through the first-login endpoint BEFORE
  // granting SUPER_ADMIN. The step-up-gated profile change endpoint is never used here.
  const generatedPassword = await resetCredential(bootstrapToken, admin.userId, bootstrapStepUpToken)
  const nextPassword = generatePassword()
  await rotateGeneratedCredential(FIXTURE.admin.username, generatedPassword, nextPassword)
  await signIn(FIXTURE.admin.username, nextPassword)

  // Step-up confirmations are single-use (the guard deletes the Redis key on success), so the
  // grant needs a fresh confirmation: the one above was consumed by the credential reset.
  await grantSuperAdmin(bootstrapToken, admin.userId,
    await obtainStepUpToken(bootstrapToken, seedAdminPassword))
  const confirmed = await hasSuperAdminRole(bootstrapToken, admin.userId)
  if (confirmed === false) {
    console.warn('prepare:e2e: SUPER_ADMIN grant returned success but role lookup did not confirm it.')
  }

  const values = {
    ...fixtureEnvValues({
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
    }),
    SEED_ADMIN_PASSWORD: seedAdminPassword,
  }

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
