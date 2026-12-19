// Guards the dev-server proxy table against the production nginx routing:
// auth-owned paths must target the auth service and must be matched before the
// generic '/api/' entry (Vite matches proxy keys in insertion order).
import assert from 'node:assert/strict'
import { dirname, join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'
import { loadConfigFromFile } from 'vite'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')

async function proxyConfig() {
  const loaded = await loadConfigFromFile({ command: 'serve', mode: 'development' }, join(root, 'vite.config.ts'))
  assert.ok(loaded, 'vite.config.ts did not load')
  const proxy = loaded.config.server?.proxy
  assert.ok(proxy && typeof proxy === 'object')
  return proxy
}

test('the dev proxy sends /api/v1/audit-logs to auth before the generic /api/ route', async () => {
  const proxy = await proxyConfig()
  const keys = Object.keys(proxy)
  assert.ok(keys.includes('/api/v1/audit-logs'), 'missing /api/v1/audit-logs proxy entry')
  assert.equal(proxy['/api/v1/audit-logs'].target, 'http://localhost:81')
  assert.ok(
    keys.indexOf('/api/v1/audit-logs') < keys.indexOf('/api/'),
    '/api/v1/audit-logs must be matched before /api/',
  )
})

test('every auth-owned dev route targets auth ahead of the generic /api/ route', async () => {
  const proxy = await proxyConfig()
  const keys = Object.keys(proxy)
  for (const path of [
    '/api/v1/auth',
    '/api/v1/roles',
    '/api/v1/audit-logs',
    '/api/v1/me',
    '/api/v1/system-configurations',
  ]) {
    assert.ok(keys.includes(path), `missing ${path}`)
    assert.equal(proxy[path].target, 'http://localhost:81', path)
    assert.ok(keys.indexOf(path) < keys.indexOf('/api/'), `${path} must precede /api/`)
  }
})
