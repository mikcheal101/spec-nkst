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

async function runQueued(token = 'tok') {
  const [action] = stepUp.queueStepUp.mock.calls.at(-1) as [(t: string) => Promise<void>, string]
  await act(() => action(token))
}

beforeEach(() => {
  vi.clearAllMocks()
  auth.hasPermission.mockReturnValue(true)
  auth.refreshPermissions.mockResolvedValue(undefined)
  for (const fn of Object.values(mutations)) fn.mockReset().mockResolvedValue(undefined)
  vi.spyOn(window, 'confirm').mockReturnValue(true)
})

describe('useUserAdminActions assign role', () => {
  it('rejects an assignment without role authority', async () => {
    auth.hasPermission.mockReturnValue(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleAssign(target, 'PASTOR'))
    expect(showErrorToast).toHaveBeenCalledWith('Not authorized')
    expect(mutations.assign).not.toHaveBeenCalled()
  })

  it('assigns a plain role and refreshes permissions', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleAssign(target, 'PASTOR'))
    expect(mutations.assign).toHaveBeenCalledWith({ userId: 'u1', roleId: 'PASTOR', stepUpToken: undefined })
    expect(showSuccessToast).toHaveBeenCalledWith('Role assigned')
    expect(auth.refreshPermissions).toHaveBeenCalled()
  })

  it('requires step-up for a super-admin role', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleAssign(target, 'super_admin'))
    expect(stepUp.queueStepUp).toHaveBeenCalledWith(expect.any(Function), 'ROLES:UPDATE')
    expect(mutations.assign).not.toHaveBeenCalled()
    await runQueued()
    expect(mutations.assign).toHaveBeenCalledWith({ userId: 'u1', roleId: 'super_admin', stepUpToken: 'tok' })
  })

  it('requires step-up when the target already holds super admin', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleAssign({ ...target, roles: ['SUPER_ADMIN'] }, 'PASTOR'))
    expect(stepUp.queueStepUp).toHaveBeenCalledOnce()
    await runQueued()
    expect(mutations.assign).toHaveBeenCalledWith({ userId: 'u1', roleId: 'PASTOR', stepUpToken: 'tok' })
  })

  it('reports assignment failures with the message or a fallback', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    mutations.assign.mockRejectedValueOnce(new Error('assign boom'))
    await act(() => result.current.handleAssign(target, 'PASTOR'))
    expect(showErrorToast).toHaveBeenCalledWith('assign boom')
    mutations.assign.mockRejectedValueOnce('plain')
    await act(() => result.current.handleAssign(target, 'PASTOR'))
    expect(showErrorToast).toHaveBeenLastCalledWith('Assign failed')
  })
})

describe('useUserAdminActions revoke role', () => {
  it('rejects a revoke without role authority', async () => {
    auth.hasPermission.mockReturnValue(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleRevoke(target, 'ADMIN'))
    expect(showErrorToast).toHaveBeenCalledWith('Not authorized')
    expect(mutations.revoke).not.toHaveBeenCalled()
  })

  it('does nothing when the confirmation is declined', async () => {
    vi.mocked(window.confirm).mockReturnValueOnce(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleRevoke(target, 'ADMIN'))
    expect(mutations.revoke).not.toHaveBeenCalled()
  })

  it('revokes a plain role and refreshes permissions', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleRevoke(target, 'PASTOR'))
    expect(mutations.revoke).toHaveBeenCalledWith({ userId: 'u1', roleId: 'PASTOR', stepUpToken: undefined })
    expect(showSuccessToast).toHaveBeenCalledWith('Role revoked')
    expect(auth.refreshPermissions).toHaveBeenCalled()
  })

  it('requires step-up for a protected revoke', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleRevoke(target, 'SUPER_ADMIN'))
    expect(stepUp.queueStepUp).toHaveBeenCalledWith(expect.any(Function), 'ROLES:UPDATE')
    await runQueued()
    expect(mutations.revoke).toHaveBeenCalledWith({ userId: 'u1', roleId: 'SUPER_ADMIN', stepUpToken: 'tok' })
  })

  it('reports revoke failures with the message or a fallback', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    mutations.revoke.mockRejectedValueOnce(new Error('revoke boom'))
    await act(() => result.current.handleRevoke(target, 'PASTOR'))
    expect(showErrorToast).toHaveBeenCalledWith('revoke boom')
    mutations.revoke.mockRejectedValueOnce('plain')
    await act(() => result.current.handleRevoke(target, 'PASTOR'))
    expect(showErrorToast).toHaveBeenLastCalledWith('Revoke failed')
  })

  it('treats a target without roles as unprotected for assign, revoke, and status', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    const plain = { id: 'u2', username: 'bo' }
    await act(() => result.current.handleAssign(plain, 'PASTOR'))
    await act(() => result.current.handleRevoke(plain, 'PASTOR'))
    await act(() => result.current.handleStatus(plain, 'DISABLED'))
    expect(stepUp.queueStepUp).not.toHaveBeenCalled()
    expect(mutations.assign).toHaveBeenCalled()
    expect(mutations.revoke).toHaveBeenCalled()
    expect(mutations.status).toHaveBeenCalled()
  })
})

describe('useUserAdminActions account status', () => {
  it('rejects a status change without account authority', async () => {
    auth.hasPermission.mockReturnValue(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleStatus(target, 'DISABLED'))
    expect(showErrorToast).toHaveBeenCalledWith('Not authorized')
    expect(mutations.status).not.toHaveBeenCalled()
  })

  it('does nothing when the confirmation is declined', async () => {
    vi.mocked(window.confirm).mockReturnValueOnce(false)
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleStatus(target, 'DISABLED'))
    expect(mutations.status).not.toHaveBeenCalled()
  })

  it('disables a plain account with the matching confirmation copy', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleStatus(target, 'DISABLED'))
    expect(window.confirm).toHaveBeenCalledWith('settings.confirmDisableAccount')
    expect(mutations.status).toHaveBeenCalledWith({ userId: 'u1', status: 'DISABLED', stepUpToken: undefined })
    expect(showSuccessToast).toHaveBeenCalledWith('User disabled')
  })

  it('enables a plain account with the matching confirmation copy', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleStatus(target, 'ACTIVE'))
    expect(window.confirm).toHaveBeenCalledWith('settings.confirmEnableAccount')
    expect(showSuccessToast).toHaveBeenCalledWith('User active')
  })

  it('requires step-up for a super-admin target', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    await act(() => result.current.handleStatus({ ...target, roles: ['SUPER_ADMIN'] }, 'DISABLED'))
    expect(stepUp.queueStepUp).toHaveBeenCalledWith(expect.any(Function), 'USERS:UPDATE')
    await runQueued()
    expect(mutations.status).toHaveBeenCalledWith({ userId: 'u1', status: 'DISABLED', stepUpToken: 'tok' })
  })

  it('reports status failures with the message or a fallback', async () => {
    const { result } = renderHook(() => useUserAdminActions())
    mutations.status.mockRejectedValueOnce(new Error('status boom'))
    await act(() => result.current.handleStatus(target, 'DISABLED'))
    expect(showErrorToast).toHaveBeenCalledWith('status boom')
    mutations.status.mockRejectedValueOnce('plain')
    await act(() => result.current.handleStatus(target, 'DISABLED'))
    expect(showErrorToast).toHaveBeenLastCalledWith('Status update failed')
  })
})
