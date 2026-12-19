import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('react-hot-toast', () => ({ default: { error: vi.fn(), success: vi.fn() } }))

function jsonResponse(body: unknown, status = 200) {
  return { ok: status >= 200 && status < 300, status, text: async () => JSON.stringify(body), json: async () => body } as any
}

function lastUrl(): string {
  const calls = (globalThis.fetch as any).mock.calls
  return String(calls[calls.length - 1][0])
}

describe('auditApi page conventions', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
    localStorage.setItem('accessToken', 't')
    ;(globalThis as any).fetch = vi.fn().mockResolvedValue(jsonResponse({ content: [] }))
  })

  it('sends the first display page as the zero-based server page', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listEvents({ page: 1, size: 20 })
    expect(lastUrl()).toContain('page=0')
    expect(lastUrl()).not.toContain('page=1')
  })

  it('omits page when the caller gives none and clamps a zero display page', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listEvents()
    expect(lastUrl()).not.toContain('page=')
    await auditApi.listEvents({ page: 0 })
    expect(lastUrl()).toContain('page=0')
  })

  it('keeps a digit-only actor as a username and sends an explicit actor id only when given', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listEvents({ page: 1, actor: '42' })
    expect(lastUrl()).toContain('actor=42')
    expect(lastUrl()).not.toContain('actorUserId')
    await auditApi.listEvents({ page: 1, actorUserId: 7 })
    expect(lastUrl()).toContain('actorUserId=7')
    expect(lastUrl()).not.toContain('actor=')
    await auditApi.listEvents({ page: 1, actor: ' alice ' })
    expect(lastUrl()).toContain('actor=alice')
    expect(lastUrl()).not.toContain('actorUserId')
  })

  it('ignores a blank actor filter', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listEvents({ actor: '   ' })
    expect(lastUrl()).not.toContain('actor')
  })

  it('builds the same URL for equivalent server-page and display-page requests', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listServerPage({ page: 0, size: 20, action: 'LOGIN' })
    const serverUrl = lastUrl()
    await auditApi.listEvents({ page: 1, size: 20, action: 'LOGIN' })
    expect(lastUrl()).toBe(serverUrl)
  })

  it('serializes every server-page filter and clamps the page window', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listServerPage({
      page: -3, size: 0, action: 'A', actor: 'alice', actorUserId: 7, targetUserId: 9, correlationId: 'c1',
    })
    const url = lastUrl()
    for (const part of ['page=0', 'size=1', 'action=A', 'actor=alice', 'actorUserId=7', 'targetUserId=9', 'correlationId=c1']) {
      expect(url).toContain(part)
    }
  })

  it('drops a non-finite actorUserId', async () => {
    const { auditApi } = await import('./api')
    await auditApi.listServerPage({ actorUserId: Number.NaN })
    expect(lastUrl()).not.toContain('actorUserId')
  })
})
