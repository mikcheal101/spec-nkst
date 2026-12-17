import { act, renderHook } from '@testing-library/react'
import toast from 'react-hot-toast'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const router = vi.hoisted(() => ({
  pathname: '/members/1',
  params: { id: '1' } as Record<string, string | undefined>,
  navigate: vi.fn(),
}))
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom')
  return {
    ...actual,
    useNavigate: () => router.navigate,
    useParams: () => router.params,
    useLocation: () => ({ pathname: router.pathname }),
  }
})
vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en' } }),
}))
vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))

const mockMutateAsync = vi.fn()
vi.mock('../../../hooks/usePeople', () => ({
  usePerson: vi.fn(), useDeacon: vi.fn(), useElder: vi.fn(),
  useUpdatePerson: vi.fn(), useUpdateDeacon: vi.fn(), useUpdateElder: vi.fn(),
  useDeletePerson: vi.fn(), useDeleteDeacon: vi.fn(), useDeleteElder: vi.fn(),
  useMakeChurchAdmin: vi.fn(),
  useMemberDirectory: vi.fn(), useAccountDirectory: vi.fn(),
}))
vi.mock('../../../hooks/useChurches', () => ({ useAllChurches: vi.fn() }))
vi.mock('../../../context/AuthContext', () => ({ useAuth: vi.fn() }))

import { usePersonDetail } from '../hooks/usePersonDetail'
import {
  useAccountDirectory, useDeacon, useDeleteDeacon, useDeleteElder, useDeletePerson,
  useElder, useMakeChurchAdmin, useMemberDirectory, usePerson,
  useUpdateDeacon, useUpdateElder, useUpdatePerson,
} from '../../../hooks/usePeople'
import { useAllChurches } from '../../../hooks/useChurches'
import { useAuth } from '../../../context/AuthContext'

const person = {
  id: 5, userId: 'u1', firstName: 'Ada', middleName: 'M', lastName: 'Obi',
  gender: 'Female', emailAddress: 'ada@example.com', tel: '555-0100',
  dateOfBirth: '1990-01-15', baptised: true,
  church: { id: 3, name: 'Grace Church' },
  baptismRecord: {
    serialNumber: 77, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall',
    baptizedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism',
  },
}

beforeEach(() => {
  vi.clearAllMocks()
  router.pathname = '/members/1'
  router.params = { id: '1' }
  mockMutateAsync.mockReset().mockResolvedValue(undefined)
  vi.mocked(useAuth).mockReturnValue({
    hasPermission: () => true,
    user: { userId: 'u1' },
  } as never)
  vi.mocked(usePerson).mockReturnValue({ data: person, isLoading: false } as never)
  vi.mocked(useDeacon).mockReturnValue({ data: undefined, isLoading: false } as never)
  vi.mocked(useElder).mockReturnValue({ data: undefined, isLoading: false } as never)
  vi.mocked(useMemberDirectory).mockReturnValue({ data: undefined, isLoading: false, isError: false } as never)
  vi.mocked(useAccountDirectory).mockReturnValue({ data: undefined, isLoading: false, isError: false } as never)
  vi.mocked(useAllChurches).mockReturnValue({ data: { content: [] } } as never)
  for (const hook of [useUpdatePerson, useUpdateDeacon, useUpdateElder, useDeletePerson,
    useDeleteDeacon, useDeleteElder, useMakeChurchAdmin]) {
    vi.mocked(hook).mockReturnValue({ mutateAsync: mockMutateAsync, isPending: false } as never)
  }
})

describe('usePersonDetail route wiring', () => {
  it('wires the member route to the person hooks and labels', () => {
    const { result } = renderHook(() => usePersonDetail())
    expect(usePerson).toHaveBeenCalledWith('1')
    expect(useDeacon).toHaveBeenCalledWith(undefined)
    expect(useElder).toHaveBeenCalledWith(undefined)
    expect(useMemberDirectory).toHaveBeenCalledWith(undefined)
    expect(useAccountDirectory).toHaveBeenCalledWith(undefined)
    expect(useAllChurches).toHaveBeenCalledWith(200, true)
    expect(result.current).toMatchObject({
      isDeacon: false, isElder: false, isAccountDirectory: false, isReadOnlyDirectory: false,
      backPath: '/members', entityLabel: 'Member', kindLabel: 'Members',
    })
    expect(vi.mocked(useUpdatePerson)).toHaveBeenCalled()
    expect(vi.mocked(useUpdateDeacon)).not.toHaveBeenCalled()
  })

  it('uses the deacon hooks and labels on a deacon route', () => {
    router.pathname = '/deacons/7'
    router.params = { id: '7' }
    vi.mocked(useDeacon).mockReturnValue({ data: person, isLoading: false } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(useDeacon).toHaveBeenCalledWith('7')
    expect(result.current).toMatchObject({
      isDeacon: true, backPath: '/deacons', entityLabel: 'Deacon', kindLabel: 'Deacons',
    })
    expect(vi.mocked(useUpdateDeacon)).toHaveBeenCalled()
    expect(vi.mocked(useDeleteDeacon)).toHaveBeenCalled()
  })

  it('uses the elder hooks and labels on an elder route', () => {
    router.pathname = '/elders/9'
    router.params = { id: '9' }
    vi.mocked(useElder).mockReturnValue({ data: person, isLoading: false } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(useElder).toHaveBeenCalledWith('9')
    expect(result.current).toMatchObject({
      isElder: true, backPath: '/elders', entityLabel: 'Elder', kindLabel: 'Elders',
    })
    expect(vi.mocked(useUpdateElder)).toHaveBeenCalled()
    expect(vi.mocked(useDeleteElder)).toHaveBeenCalled()
  })

  it('projects the account directory for by-user routes', () => {
    router.pathname = '/members/by-user/u9'
    router.params = { userId: 'u9' }
    vi.mocked(useAccountDirectory).mockReturnValue({
      data: { fullName: 'Ada Account', username: 'ada', church: { name: 'Grace' }, email: 'a@b.c', phoneNumber: '123' },
      isLoading: false, isError: false,
    } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(useAccountDirectory).toHaveBeenCalledWith('u9')
    expect(usePerson).toHaveBeenCalledWith(undefined)
    expect(useAllChurches).toHaveBeenCalledWith(200, false)
    expect(result.current.readonlyModel).toMatchObject({
      heading: 'scoping.readOnlyProfileHeading', displayName: 'Ada Account',
      churchName: 'Grace', email: 'a@b.c', phone: '123',
    })
  })

  it('falls back to the read-only directory without member authority', () => {
    vi.mocked(useAuth).mockReturnValue({ hasPermission: () => false, user: null } as never)
    router.pathname = '/members/3'
    router.params = { id: '3' }
    vi.mocked(useMemberDirectory).mockReturnValue({
      data: { firstName: 'Ada', lastName: 'Obi' }, isLoading: true, isError: true,
    } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(useMemberDirectory).toHaveBeenCalledWith('3')
    expect(usePerson).toHaveBeenCalledWith(undefined)
    expect(result.current.readonlyModel).toMatchObject({
      loading: true, unavailable: true, heading: 'scoping.readOnlyMemberHeading',
    })
  })

  it('goes back through history when available and falls back to the section route', () => {
    const { result } = renderHook(() => usePersonDetail())
    const length = vi.spyOn(window.history, 'length', 'get').mockReturnValue(2)
    act(() => result.current.goBack())
    expect(router.navigate).toHaveBeenCalledWith(-1)
    length.mockReturnValue(1)
    act(() => result.current.goBack())
    expect(router.navigate).toHaveBeenLastCalledWith('/members')
    length.mockRestore()
  })
})

describe('usePersonDetail edit and delete flows', () => {
  it('prefills the edit form from the person and its baptism record', () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.openEdit())
    expect(result.current.showEdit).toBe(true)
    expect(result.current.editForm).toMatchObject({
      firstName: 'Ada', middleName: 'M', gender: 'Female', emailAddress: 'ada@example.com', tel: '555-0100',
      isBaptised: true, churchId: '3', serialNumber: '77', dateOfBaptism: '2015-06-20',
      worshipCenter: 'Main Hall', baptisedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism',
    })
  })

  it('prefills safe defaults when optional person fields are absent', () => {
    vi.mocked(usePerson).mockReturnValue({
      data: { id: 6, firstName: 'Bo', lastName: 'Doe' }, isLoading: false,
    } as never)
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.openEdit())
    expect(result.current.editForm).toMatchObject({
      middleName: '', gender: 'Male', emailAddress: '', tel: '', isBaptised: false,
      churchId: '', serialNumber: '', dateOfBaptism: '', worshipCenter: '',
      bibleVerse: '', baptisedBy: '', remark: '',
    })
  })

  it('sends null for empty optional fields and tolerates missing churches', async () => {
    vi.mocked(useAllChurches).mockReturnValue({ data: undefined } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(result.current.churches).toEqual([])
    act(() => result.current.setEditForm({
      ...result.current.editForm, isBaptised: true, middleName: '', churchId: '',
      serialNumber: '', dateOfBaptism: '', worshipCenter: '', bibleVerse: '',
      baptisedBy: '', remark: '',
    }))
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    expect(mockMutateAsync).toHaveBeenCalledWith({
      id: '5',
      data: expect.objectContaining({
        middleName: null, churchId: null, serialNumber: null, dateOfBaptism: null,
        worshipCenter: null, bibleVerse: null, baptisedBy: null, remark: null,
      }),
    })
  })

  it('returns early from every handler when there is no person', async () => {
    vi.mocked(usePerson).mockReturnValue({ data: undefined, isLoading: false } as never)
    const { result } = renderHook(() => usePersonDetail())
    await act(async () => {
      result.current.openEdit()
      await result.current.handleEdit({ preventDefault: vi.fn() } as never)
      await result.current.handleDelete()
      await result.current.handleMakeAdmin()
    })
    expect(result.current.showEdit).toBe(false)
    expect(mockMutateAsync).not.toHaveBeenCalled()
  })

  it('submits baptism fields and closes the form on success', async () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.openEdit())
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    expect(mockMutateAsync).toHaveBeenCalledWith({
      id: '5',
      data: expect.objectContaining({
        firstName: 'Ada', middleName: 'M', churchId: 3, isBaptised: true,
        serialNumber: 77, dateOfBaptism: '2015-06-20', worshipCenter: 'Main Hall',
        baptisedBy: 'Pastor James', bibleVerse: 'John 3:16', remark: 'First baptism',
      }),
    })
    expect(toast.success).toHaveBeenCalledWith('Member updated')
    expect(result.current.showEdit).toBe(false)
  })

  it('omits baptism fields when the person is not baptised', async () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.openEdit())
    act(() => result.current.setEditForm({ ...result.current.editForm, isBaptised: false }))
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    const payload = mockMutateAsync.mock.calls.at(-1)?.[0] as { data: Record<string, unknown> }
    expect(payload.data).not.toHaveProperty('serialNumber')
    expect(payload.data).not.toHaveProperty('dateOfBaptism')
  })

  it('reports edit failures with the error message or a fallback', async () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.openEdit())
    mockMutateAsync.mockRejectedValueOnce(new Error('update boom'))
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    expect(toast.error).toHaveBeenCalledWith('update boom')
    mockMutateAsync.mockRejectedValueOnce('plain')
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    expect(toast.error).toHaveBeenLastCalledWith('Failed to update member')
  })

  it('deletes through the mutation and returns to the section route', async () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.setDeleteTarget(true))
    await act(() => result.current.handleDelete())
    expect(mockMutateAsync).toHaveBeenCalledWith('5')
    expect(toast.success).toHaveBeenCalledWith('Member deleted')
    expect(router.navigate).toHaveBeenCalledWith('/members', { replace: true })
    expect(result.current.deleteTarget).toBe(false)
  })

  it('reports delete failures and still closes the confirmation', async () => {
    const { result } = renderHook(() => usePersonDetail())
    act(() => result.current.setDeleteTarget(true))
    mockMutateAsync.mockRejectedValueOnce(new Error('delete boom'))
    await act(() => result.current.handleDelete())
    expect(toast.error).toHaveBeenCalledWith('delete boom')
    expect(result.current.deleteTarget).toBe(false)
    mockMutateAsync.mockRejectedValueOnce('plain')
    await act(() => result.current.handleDelete())
    expect(toast.error).toHaveBeenLastCalledWith('Failed to delete member')
  })

  it('promotes to church admin and reports both outcomes', async () => {
    const { result } = renderHook(() => usePersonDetail())
    await act(() => result.current.handleMakeAdmin())
    expect(toast.success).toHaveBeenCalledWith('Member is now church admin')
    mockMutateAsync.mockRejectedValueOnce(new Error('admin boom'))
    await act(() => result.current.handleMakeAdmin())
    expect(toast.error).toHaveBeenCalledWith('admin boom')
    mockMutateAsync.mockRejectedValueOnce('plain')
    await act(() => result.current.handleMakeAdmin())
    expect(toast.error).toHaveBeenLastCalledWith('Failed to make admin')
  })
})

describe('usePersonDetail derived fields', () => {
  it('detects self, initials, full name, age, and contact fallbacks', () => {
    const { result } = renderHook(() => usePersonDetail())
    expect(result.current.isSelf).toBe(true)
    expect(result.current.initials).toBe('AO')
    expect(result.current.fullName).toBe('Ada M Obi')
    expect(result.current.age).toBeTypeOf('number')
    expect(result.current.contactEmail).toBe('ada@example.com')
    expect(result.current.contactPhone).toBe('555-0100')
    expect(result.current.churchName).toBe('Grace Church')
    expect(result.current.churchId).toBe(3)
  })

  it('handles a missing user id, church, and contact details', () => {
    vi.mocked(useAuth).mockReturnValue({ hasPermission: () => true, user: {} } as never)
    vi.mocked(usePerson).mockReturnValue({
      data: { id: 7, firstName: '', lastName: '', email: 'e@x.y', phoneNumber: '999' },
      isLoading: false,
    } as never)
    const { result } = renderHook(() => usePersonDetail())
    expect(result.current.isSelf).toBe(false)
    expect(result.current.initials).toBe('')
    expect(result.current.contactEmail).toBe('e@x.y')
    expect(result.current.contactPhone).toBe('999')
    expect(result.current.churchName).toBeUndefined()
    expect(result.current.churchId).toBeNull()
    expect(result.current.age).toBeNull()
  })
})
