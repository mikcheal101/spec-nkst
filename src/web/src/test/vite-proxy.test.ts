// @vitest-environment node
/**
 * Guards the dev-server proxy table against the production nginx routing:
 * auth-owned paths must target the auth service, nested user resources stay on
 * api-service, and every specific route must be matched before the generic
 * '/api/' entry (Vite matches proxy keys in insertion order).
 */
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'
import { loadConfigFromFile, type ProxyOptions } from 'vite'

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..')
const AUTH = 'http://localhost:81'
const API = 'http://localhost:82'

async function proxyConfig(): Promise<Record<string, string | ProxyOptions>> {
  const loaded = await loadConfigFromFile(
    { command: 'serve', mode: 'development' },
    join(root, 'vite.config.ts'),
  )
  expect(loaded, 'vite.config.ts did not load').toBeTruthy()
  const proxy = loaded?.config.server?.proxy
  expect(proxy && typeof proxy === 'object').toBe(true)
  return proxy as Record<string, string | ProxyOptions>
}

/** Vite's context match: a key starting with `^` is a RegExp, otherwise a prefix. */
function matches(context: string, path: string): boolean {
  // eslint-disable-next-line security/detect-non-literal-regexp -- contexts are the trusted literal keys of vite.config.ts
  return context.startsWith('^') ? new RegExp(context).test(path) : path.startsWith(context)
}

/** The first proxy entry Vite would use for a path (insertion order wins). */
function targetFor(proxy: Record<string, string | ProxyOptions>, path: string): string | undefined {
  const key = Object.keys(proxy).find((context) => matches(context, path))
  if (!key) return undefined
  const entry = proxy[key]
  return typeof entry === 'string' ? entry : entry.target
}

/** Auth-owned proxy key plus a sample path it must serve. */
const AUTH_ROUTES: Array<[key: string, sample: string]> = [
  ['/api/v1/auth', '/api/v1/auth/login'],
  ['/api/v1/roles', '/api/v1/roles'],
  ['/api/v1/audit-logs', '/api/v1/audit-logs?page=0'],
  ['^/api/v1/me(/|\\?|$)', '/api/v1/me/permissions'],
  ['/api/v1/system-configurations', '/api/v1/system-configurations'],
  ['^/api/v1/users(/|\\?|$)', '/api/v1/users'],
  ['^/api/v1/profile/change-password(\\?|$)', '/api/v1/profile/change-password'],
]

describe('vite dev proxy', () => {
  it('routes auth-owned paths to auth ahead of the generic /api/ entry', async () => {
    const proxy = await proxyConfig()
    const keys = Object.keys(proxy)
    for (const [key, sample] of AUTH_ROUTES) {
      expect(keys, `missing ${key}`).toContain(key)
      expect(targetFor(proxy, sample), sample).toBe(AUTH)
      expect(keys.indexOf(key), `${key} must precede /api/`).toBeLessThan(keys.indexOf('/api/'))
    }
  })

  it('resolves paths the way the nginx edge does', async () => {
    const proxy = await proxyConfig()
    const cases: Array<[path: string, target: string]> = [
      // /api/v1/me is an exact segment, so it never swallows /api/v1/members.
      ['/api/v1/me', AUTH],
      ['/api/v1/me/permissions', AUTH],
      ['/api/v1/members', API],
      ['/api/v1/members/7/tier', API],
      // Users are auth-owned except the api-service nested resources.
      ['/api/v1/users', AUTH],
      ['/api/v1/users/7/roles', AUTH],
      ['/api/v1/users/7/church-scopes', API],
      ['/api/v1/users/7/conversations/2', API],
      // Query text must never redirect a path: nginx matches the path only, so
      // `/api/v1/users/7` stays on auth even when the query names a nested route.
      ['/api/v1/users/7?next=/church-scopes', AUTH],
      ['/api/v1/users/7?next=/conversations/2', AUTH],
      // Only the exact password-change path is auth-owned.
      ['/api/v1/profile/change-password', AUTH],
      ['/api/v1/profile', API],
      ['/api/v1/profile/change-password-extra', API],
      ['/api/v1/audit-logs', AUTH],
      // Vite matches proxy contexts against req.url, query included, while
      // nginx matches the path only: anchored regexes must tolerate `?`.
      ['/api/v1/me?x=1', AUTH],
      ['/api/v1/me/permissions?x=1', AUTH],
      ['/api/v1/users?page=1', AUTH],
      ['/api/v1/users/7/roles?x=1', AUTH],
      ['/api/v1/users/7/church-scopes?x=1', API],
      ['/api/v1/users/7/conversations/2?x=1', API],
      ['/api/v1/profile/change-password?x=1', AUTH],
      ['/api/v1/profile/change-password-extra?x=1', API],
    ]
    for (const [path, target] of cases) {
      expect(targetFor(proxy, path), path).toBe(target)
    }
  })
})
