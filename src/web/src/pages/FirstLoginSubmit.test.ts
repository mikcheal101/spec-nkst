vi.mock('../shared/utils/swal', () => ({ showErrorToast: vi.fn() }))

import { submitRotationForm, type RotationContext } from './FirstLoginSubmit'

function context(overrides: Partial<RotationContext> = {}): RotationContext {
  return {
    username: 'temporary-user',
    target: '/dashboard',
    rotate: vi.fn().mockResolvedValue({ changed: true }),
    relogin: vi.fn().mockResolvedValue(null),
    navigate: vi.fn(),
    clearSession: vi.fn(),
    t: (key: string) => key,
    ...overrides,
  }
}

beforeEach(() => {
  vi.clearAllMocks()
  localStorage.clear()
})

describe('submitRotationForm refresh failure', () => {
  it('clears dead temp tokens at once then shows sign-in-again state', async () => {
    localStorage.setItem('accessToken', 'stale-access')
    localStorage.setItem('refreshToken', 'stale-refresh')
    const ctx = context({ relogin: vi.fn().mockResolvedValue('Session refresh failed') })

    const outcome = await submitRotationForm('Temp!Passw0rd123', 'Rotated!Passw0rd123', 'Rotated!Passw0rd123', ctx)

    expect(ctx.clearSession).not.toHaveBeenCalled()
    expect(localStorage.getItem('accessToken')).toBeNull()
    expect(localStorage.getItem('refreshToken')).toBeNull()
    expect(outcome.refreshFailed).toBe(true)
    expect(outcome.error).toBe('firstLogin.signInAgain')
    expect(ctx.navigate).not.toHaveBeenCalled()
  })

  it('keeps the session and resumes the target on a full win', async () => {
    const ctx = context()

    const outcome = await submitRotationForm('Temp!Passw0rd123', 'Rotated!Passw0rd123', 'Rotated!Passw0rd123', ctx)

    expect(ctx.navigate).toHaveBeenCalledWith('/dashboard', { replace: true })
    expect(ctx.clearSession).not.toHaveBeenCalled()
    expect(outcome.refreshFailed).toBe(false)
  })

  it('leaves storage alone when validation blocks the API', async () => {
    localStorage.setItem('accessToken', 'live-access')
    const rotate = vi.fn()
    const ctx = context({ rotate })

    await submitRotationForm('Temp!Passw0rd123', 'Rotated!Passw0rd123', 'Different!Passw0rd456', ctx)

    expect(rotate).not.toHaveBeenCalled()
    expect(localStorage.getItem('accessToken')).toBe('live-access')
  })
})
