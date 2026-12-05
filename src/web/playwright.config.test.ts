import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

type PlaywrightProject = { name?: string; use?: Record<string, unknown> }
type PlaywrightConfig = { projects?: PlaywrightProject[] }

describe('playwright.config Edge resilience', () => {
  beforeEach(() => {
    vi.resetModules()
  })

  afterEach(() => {
    vi.unstubAllEnvs()
    vi.doUnmock('node:fs')
    vi.restoreAllMocks()
  })

  it('loads when no Edge binary is discoverable', async () => {
    vi.stubEnv('PLAYWRIGHT_EDGE_PATH', '')
    vi.doMock('node:fs', async () => {
      const actual = await vi.importActual<typeof import('node:fs')>('node:fs')
      return { ...actual, default: { ...actual, existsSync: () => false } }
    })
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const config = (await import('./playwright.config')).default as PlaywrightConfig
    expect(config.projects?.map((project) => project.name)).toEqual(['chromium', 'firefox', 'webkit', 'edge', 'chromium-tablet', 'chromium-mobile'])
    const edge = config.projects?.find((project) => project.name === 'edge')
    expect(edge?.use?.channel).toBe('msedge')
  })

  it('honors an explicitly configured Edge executable path', async () => {
    vi.stubEnv('PLAYWRIGHT_EDGE_PATH', '/opt/microsoft-edge/msedge')
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const config = (await import('./playwright.config')).default as PlaywrightConfig
    const edge = config.projects?.find((project) => project.name === 'edge')
    expect(edge?.use?.executablePath).toBe('/opt/microsoft-edge/msedge')
    expect(edge?.use?.channel).toBeUndefined()
  })

  function mockEnvFile(text: string) {
    vi.doMock('node:fs', async () => {
      const actual = await vi.importActual<typeof import('node:fs')>('node:fs')
      return {
        ...actual,
        default: { ...actual, existsSync: () => true, readFileSync: () => text },
      }
    })
  }

  it('uses the .env.e2e base URL when the shell environment is blank', async () => {
    vi.stubEnv('PLAYWRIGHT_BASE_URL', '')
    vi.stubEnv('PLAYWRIGHT_EDGE_PATH', '')
    mockEnvFile('PLAYWRIGHT_BASE_URL=http://file:3000\n')
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const config = (await import('./playwright.config')).default as PlaywrightConfig
    expect(config.use?.baseURL).toBe('http://file:3000')
    for (const project of config.projects ?? []) {
      expect(project.use?.baseURL).toBe('http://file:3000')
    }
  })

  it('prefers the shell environment base URL over .env.e2e', async () => {
    vi.stubEnv('PLAYWRIGHT_BASE_URL', 'http://shell:3000')
    vi.stubEnv('PLAYWRIGHT_EDGE_PATH', '')
    mockEnvFile('PLAYWRIGHT_BASE_URL=http://file:3000\n')
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const config = (await import('./playwright.config')).default as PlaywrightConfig
    expect(config.use?.baseURL).toBe('http://shell:3000')
  })

  it('parses export-prefixed keys from .env.e2e', async () => {
    vi.stubEnv('PLAYWRIGHT_BASE_URL', '')
    vi.stubEnv('PLAYWRIGHT_EDGE_PATH', '')
    mockEnvFile('export PLAYWRIGHT_BASE_URL="http://export:3000"\n')
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const config = (await import('./playwright.config')).default as PlaywrightConfig
    expect(config.use?.baseURL).toBe('http://export:3000')
  })
})
