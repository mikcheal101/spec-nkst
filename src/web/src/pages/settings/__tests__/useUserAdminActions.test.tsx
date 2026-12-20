import { act, renderHook } from '@testing-library/react'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const auth = vi.hoisted(() => ({ hasPermission: vi.fn(), refreshPermissions: vi.fn() }))
vi.mock('react-i18next', () => ({ useTranslation: () => ({ t: (key: string) => key }) }))
vi.mock('../../../shared/utils/swal', () => ({ showErrorToast: vi.fn(), showSuccessToast: vi.fn() }))
vi.mock('../../../context/AuthContext', () => ({ useAuth: () => auth }))
const mutations = vi.hoisted(() => ({
  register: vi.fn(), assign: vi.fn(), revoke: vi.fn(), status: vi.fn(), reset: vi.fn(),
}))
vi.mock('../../../hooks/useAuth', () => ({
  useRegister: () => ({ mutateAsync: mutations.register, isPending: false }),
  useAssignRole: () => ({ mutateAsync: mutations.assign, isPending: false }),
  useRevokeRole: () => ({ mutateAsync: mutations.revoke, isPending: false }),
  useSetUserStatus: () => ({ mutateAsync: mutations.status, isPending: false }),
}))
vi.mock('../../../hooks/useSecurityState', () => ({
  useResetUserCredential: () => ({ mutateAsync: mutations.reset, isPending: false }),
}))
const stepUp = vi.hoisted(() => ({
  queueStepUp: vi.fn(), runStepUpConfirm: vi.fn(), closeStepUp: vi.fn(),
  stepUpOpen: false, stepUpLoading: false,
}))
vi.mock('../useStepUpAction', () => ({ useStepUpAction: () => stepUp }))

import { useUserAdminActions } from '../useUserAdminActions'
import { showErrorToast, showSuccessToast } from '../../../shared/utils/swal'

const target = { id: 'u1', username: 'ada', roles: ['ADMIN'] }
const submit = { preventDefault: vi.fn() } as never

async function runQueued(token = 'tok') {
  const [action] = stepUp.queueStepUp.mock.calls.at(-1) as [(t: string) => Promise<void>, string]
  await act(() => action(token))
}

beforeEach(() => {
  vi.clearAllMocks()
  auth.hasPermission.mockReturnValue(true)
  auth.refreshPermissions.mockResolvedValue(undefined)
  for (const fn of Object.values(mutations)) fn.mockReset().mockResolvedValue(undefined)
  mutations.reset.mockResolvedValue({ username: 'ada', temporaryPassword: 'tmp', expiresAt: 'soon' })
  vi.spyOn(window, 'confirm').mockReturnValue(true)
})

describe('useUserAdminActions add user', () => {
  it('exposes permissions and step-up state', () => {
    const { result } = renderHook(() => useUserAdminActions())
    expect(result.current).toMatchObject({
      canManageUsers: true, canAssignRoles: true, canManageUserAccounts: true,
      stepUpOpen: false, stepUpLoading: false,
    })
    expect(result.current.runStepUpConfirm).toBe(stepUp.runStepUpConfirm)
    expect(result.current.closeStepUp).toBe(stepUp.closeStepUp)
  })

  it('rejects an add when the caller cannot manage accounts', async () => {
    auth.hasPermission.mockReturnValue(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleAddUser(submit))
    expect(showErrorToast).toHaveBeenCalledWith('Not authorized')
    expect(mutations.register).not.toHaveBeenCalled()
  })

  it('ignores an empty username', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('   '))
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.register).not.toHaveBeenCalled()
  })

  it('creates the user, assigns the role, and resets the form', async () => {
    mutations.register.mockResolvedValue({ id: 'u2' })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => { result.current.setShowAdd(true); result.current.setNewUsername(' new ') })
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.register).toHaveBeenCalledWith({ username: 'new' })
    expect(mutations.assign).toHaveBeenCalledWith({ userId: 'u2', roleId: 'MEMBER' })
    expect(showSuccessToast).toHaveBeenCalledWith('User created')
    expect(result.current.showAdd).toBe(false)
    expect(result.current.newUsername).toBe('')
  })

  it('reads the id from a response envelope', async () => {
    mutations.register.mockResolvedValue({ data: { id: 'u3' } })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.assign).toHaveBeenCalledWith({ userId: 'u3', roleId: 'MEMBER' })
  })

  it('asks for a separate role assignment without role authority', async () => {
    auth.hasPermission.mockImplementation((req: string | string[]) => {
      const values = Array.isArray(req) ? req : [req]
      return !values.includes('ROLES:UPDATE')
    })
    mutations.register.mockResolvedValue({ id: 'u2' })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.assign).not.toHaveBeenCalled()
    expect(showErrorToast).toHaveBeenCalledWith('settings.roleAssignSeparate')
  })

  it('never assigns a role when the picker is unusable without ROLES:VIEW', async () => {
    // ROLES:UPDATE alone leaves the picker disabled (GET /roles needs VIEW);
    // assigning the default role anyway would grant a role the admin could
    // not see or choose.
    auth.hasPermission.mockImplementation((req: string | string[]) => {
      const values = Array.isArray(req) ? req : [req]
      return !values.includes('ROLES:VIEW')
    })
    mutations.register.mockResolvedValue({ id: 'u2' })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.assign).not.toHaveBeenCalled()
    expect(showErrorToast).toHaveBeenCalledWith('settings.roleAssignSeparate')
  })

  it('reveals a one-time credential with fallback fields and dismisses it', async () => {
    mutations.register.mockResolvedValue({ id: 'u2', oneTimePassword: 'otp' })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    await act(() => result.current.handleAddUser(submit))
    expect(result.current.revealedCredential).toEqual({
      username: 'new', temporaryPassword: 'otp', expiresAt: '',
    })
    act(() => result.current.dismissCredential())
    expect(result.current.revealedCredential).toBeNull()
  })

  it('skips role assignment when no role is selected', async () => {
    mutations.register.mockResolvedValue({ id: 'u2' })
    const { result } = renderHook(() => useUserAdminActions())
    act(() => { result.current.setNewUsername('new'); result.current.setNewRole('') })
    await act(() => result.current.handleAddUser(submit))
    expect(mutations.assign).not.toHaveBeenCalled()
    expect(showErrorToast).not.toHaveBeenCalled()
  })

  it('keeps the created user when role assignment fails', async () => {
    mutations.register.mockResolvedValue({ id: 'u2' })
    mutations.assign.mockRejectedValue(new Error('role boom'))
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    await act(() => result.current.handleAddUser(submit))
    expect(showSuccessToast).toHaveBeenCalledWith('User created')
    expect(showErrorToast).not.toHaveBeenCalled()
  })

  it('reports add failures with the message or a fallback', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    act(() => result.current.setNewUsername('new'))
    mutations.register.mockRejectedValueOnce(new Error('register boom'))
    await act(() => result.current.handleAddUser(submit))
    expect(showErrorToast).toHaveBeenCalledWith('register boom')
    mutations.register.mockRejectedValueOnce('plain')
    await act(() => result.current.handleAddUser(submit))
    expect(showErrorToast).toHaveBeenLastCalledWith('Create failed')
  })
})

describe('useUserAdminActions credential reset', () => {
  it('rejects a reset when the caller cannot manage accounts', async () => {
    auth.hasPermission.mockReturnValue(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential(target))
    expect(showErrorToast).toHaveBeenCalledWith('Not authorized')
    expect(mutations.reset).not.toHaveBeenCalled()
  })

  it('does nothing when the confirmation is declined', async () => {
    vi.mocked(window.confirm).mockReturnValueOnce(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential(target))
    expect(mutations.reset).not.toHaveBeenCalled()
  })

  it('resets a plain account and reveals the credential', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential(target))
    expect(mutations.reset).toHaveBeenCalledWith({ userId: 'u1', stepUpToken: undefined })
    expect(showSuccessToast).toHaveBeenCalledWith('Credential reset')
    expect(result.current.revealedCredential).toEqual({
      username: 'ada', temporaryPassword: 'tmp', expiresAt: 'soon',
    })
  })

  it('falls back to the row username when the response omits it', async () => {
    mutations.reset.mockResolvedValue({ temporaryPassword: 'tmp', expiresAt: 'soon' })
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential(target))
    expect(result.current.revealedCredential?.username).toBe('ada')
  })

  it('treats a target without roles as unprotected', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential({ id: 'u2', username: 'bo' }))
    expect(stepUp.queueStepUp).not.toHaveBeenCalled()
    expect(mutations.reset).toHaveBeenCalled()
  })

  it('requires step-up for a super-admin target', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleResetCredential({ ...target, roles: ['SUPER_ADMIN'] }))
    expect(stepUp.queueStepUp).toHaveBeenCalledWith(expect.any(Function), 'USERS:UPDATE')
    expect(mutations.reset).not.toHaveBeenCalled()
    await runQueued()
    expect(mutations.reset).toHaveBeenCalledWith({ userId: 'u1', stepUpToken: 'tok' })
  })

  it('reports reset failures with the message or a fallback', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    mutations.reset.mockRejectedValueOnce(new Error('reset boom'))
    await act(() => result.current.handleResetCredential(target))
    expect(showErrorToast).toHaveBeenCalledWith('reset boom')
    mutations.reset.mockRejectedValueOnce('plain')
    await act(() => result.current.handleResetCredential(target))
    expect(showErrorToast).toHaveBeenLastCalledWith('Credential reset failed')
  })
})
