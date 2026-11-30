import crypto from 'node:crypto'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const WEB_DIR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const ENV_PATH = path.join(WEB_DIR, '.env.e2e')
const AUTH_API_URL = process.env.E2E_AUTH_API_URL || 'http://127.0.0.1:81'
const API_URL = process.env.E2E_API_URL || 'http://127.0.0.1:82'

// Non-production canonical seed identity from src/api/auth/.../canonical-baseline.json.
// Used only for the first local bootstrap; CI must inject explicit secrets.
const LOCAL_BOOTSTRAP = { username: 'super-admin', password: 'super-admin' }

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

export function parseEnvFile(text) {
  const entries = new Map()
  for (const rawLine of text.split(/\r?\n/)) {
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

export function withGeneratedCredentials(existingText, username, password) {
  const keptLines = existingText
    .split(/\r?\n/)
    .filter((line) => !/^\s*(?:export\s+)?PROFILE_E2E_(?:USERNAME|PASSWORD)\s*=/.test(line))
    .join('\n')
    .trimEnd()
  const prefix = keptLines ? `${keptLines}\n` : ''
  return [
    prefix,
    `PROFILE_E2E_USERNAME=${JSON.stringify(username)}\n`,
    `PROFILE_E2E_PASSWORD=${JSON.stringify(password)}\n`,
  ].join('')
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

function bootstrapCredentials(localEnv) {
  const envUsername = process.env.NKST_E2E_BOOTSTRAP_USERNAME?.trim()
  const envPassword = process.env.NKST_E2E_BOOTSTRAP_PASSWORD
  if (envUsername && envPassword) return { username: envUsername, password: envPassword }

  if (process.env.CI) {
    throw new Error(
      'CI must set NKST_E2E_BOOTSTRAP_USERNAME and NKST_E2E_BOOTSTRAP_PASSWORD from the secret store (or set PROFILE_E2E_USERNAME/PROFILE_E2E_PASSWORD directly).',
    )
  }

  const localUsername = localEnv.get('PROFILE_E2E_USERNAME')
  const localPassword = localEnv.get('PROFILE_E2E_PASSWORD')
  if (usableLocalValue(localUsername) && usableLocalValue(localPassword)) {
    return { username: localUsername, password: localPassword }
  }
  return LOCAL_BOOTSTRAP
}

async function findActiveChurch(token) {
  const result = await apiRequest(`${API_URL}/api/v1/churches?page=0&size=50`, {
    headers: { authorization: `Bearer ${token}` },
  })
  assertOk(result, 'List churches')
  const body = result.body?.data ?? result.body
  const content = Array.isArray(body) ? body : body?.content ?? []
  const church = content.find((item) => String(item?.status ?? '').toUpperCase() === 'ACTIVE') ?? content[0]
  if (!church?.id) {
    throw new Error('No church exists for the generated E2E member. Seed an active church first.')
  }
  return church.id
}

async function createMember(token, churchId) {
  for (let attempt = 0; attempt < 3; attempt++) {
    const tel = generateUsername()
    const result = await apiRequest(`${API_URL}/api/v1/members`, {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({
        tel,
        firstName: 'E2E',
        middleName: '',
        lastName: 'Profile',
        gender: 'MALE',
        emailAddress: `e2e-${tel}@example.test`,
        churchId,
        isBaptised: false,
        isAdmin: false,
      }),
    })
    if (result.ok) {
      const body = result.body?.data ?? result.body
      if (!body?.id) throw new Error('Member creation succeeded without a member id')
      return { memberId: body.id, tel }
    }
    if (result.status === 409 && attempt < 2) continue
    assertOk(result, 'Create E2E member')
  }
  throw new Error('Could not allocate a unique E2E member telephone number')
}

async function waitForLinkedUserId(memberId, token) {
  for (let attempt = 0; attempt < 30; attempt++) {
    const result = await apiRequest(`${API_URL}/api/v1/members/${memberId}`, {
      headers: { authorization: `Bearer ${token}` },
    })
    if (result.ok) {
      const body = result.body?.data ?? result.body
      if (body?.userId != null) return body.userId
    }
    await sleep(500)
  }
  throw new Error(`Member ${memberId} was not linked to an auth user. Check Kafka connectivity.`)
}

async function grantSuperAdmin(token, userId) {
  const result = await apiRequest(`${AUTH_API_URL}/api/v1/users/${userId}/roles/SUPER_ADMIN`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      authorization: `Bearer ${token}`,
    },
    body: '{}',
  })
  assertOk(result, `Grant SUPER_ADMIN to user ${userId}`)
}

async function rotatePassword(username, initialPassword, nextPassword) {
  const initialToken = await signIn(username, initialPassword)
  const stepUp = await apiRequest(`${AUTH_API_URL}/api/v1/auth/step-up`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      authorization: `Bearer ${initialToken}`,
    },
    body: JSON.stringify({ password: initialPassword }),
  })
  assertOk(stepUp, 'Step-up verification')
  const stepUpToken = stepUp.body?.stepUpToken ?? stepUp.body?.data?.stepUpToken
  if (!stepUpToken) throw new Error('Step-up verification returned no stepUpToken')

  const change = await apiRequest(`${AUTH_API_URL}/api/v1/profile/change-password`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      authorization: `Bearer ${initialToken}`,
    },
    body: JSON.stringify({
      currentPassword: initialPassword,
      newPassword: nextPassword,
      stepUpToken,
    }),
  })
  assertOk(change, 'Rotate generated E2E password')
}

async function main() {
  if (process.env.PROFILE_E2E_USERNAME?.trim() && process.env.PROFILE_E2E_PASSWORD?.trim()) {
    console.log('prepare:e2e: using credentials from the environment; skipping provisioning.')
    return
  }

  const existingText = fs.existsSync(ENV_PATH) ? fs.readFileSync(ENV_PATH, 'utf8') : ''
  const localEnv = parseEnvFile(existingText)
  const bootstrap = bootstrapCredentials(localEnv)

  await waitForServices()
  const bootstrapToken = await signIn(bootstrap.username, bootstrap.password)
  const churchId = await findActiveChurch(bootstrapToken)
  const { memberId, tel } = await createMember(bootstrapToken, churchId)
  const userId = await waitForLinkedUserId(memberId, bootstrapToken)
  await grantSuperAdmin(bootstrapToken, userId)

  const password = generatePassword()
  await rotatePassword(tel, tel, password)
  await signIn(tel, password)

  fs.writeFileSync(ENV_PATH, withGeneratedCredentials(existingText, tel, password), { mode: 0o600 })
  fs.chmodSync(ENV_PATH, 0o600)
  console.log(`prepare:e2e: generated linked E2E user ${tel} (user id ${userId}); wrote ${ENV_PATH}`)
}

const invokedPath = process.argv[1] ? path.resolve(process.argv[1]) : ''
if (invokedPath === fileURLToPath(import.meta.url)) {
  main().catch((error) => {
    console.error(`prepare:e2e failed: ${error.message}`)
    process.exit(1)
  })
}
