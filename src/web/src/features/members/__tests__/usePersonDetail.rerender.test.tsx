import { act, renderHook } from '@testing-library/react'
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

const mutations = vi.hoisted(() => ({
  personUpdate: vi.fn(), deaconUpdate: vi.fn(), elderUpdate: vi.fn(),
  personDelete: vi.fn(), deaconDelete: vi.fn(), elderDelete: vi.fn(),
}))

// Each fake mutation hook stores its entity tag in a hook slot. If a route
// change reuses a slot for a different hook, the new hook reads the old tag.
vi.mock('../../../hooks/usePeople', async () => {
  const { useState } = await import('react')
  const useTaggedMutation = (tag: string, mutateAsync: ReturnType<typeof vi.fn>) => {
    const [slot] = useState(tag)
    return { mutateAsync: slot === tag ? mutateAsync : vi.fn(), isPending: slot !== tag }
  }
  return {
    usePerson: vi.fn(), useDeacon: vi.fn(), useElder: vi.fn(),
    useUpdatePerson: () => useTaggedMutation('person-update', mutations.personUpdate),
    useUpdateDeacon: () => useTaggedMutation('deacon-update', mutations.deaconUpdate),
    useUpdateElder: () => useTaggedMutation('elder-update', mutations.elderUpdate),
    useDeletePerson: () => useTaggedMutation('person-delete', mutations.personDelete),
    useDeleteDeacon: () => useTaggedMutation('deacon-delete', mutations.deaconDelete),
    useDeleteElder: () => useTaggedMutation('elder-delete', mutations.elderDelete),
    useMakeChurchAdmin: () => ({ mutateAsync: vi.fn(), isPending: false }),
    useMemberDirectory: () => ({ data: undefined, isLoading: false, isError: false }),
    useAccountDirectory: () => ({ data: undefined, isLoading: false, isError: false }),
  }
})
vi.mock('../../../hooks/useChurches', () => ({
  useAllChurches: () => ({ data: { content: [{ id: 3, name: 'Grace Church' }] } }),
}))
vi.mock('../../../context/AuthContext', () => ({ useAuth: vi.fn() }))

import { usePersonDetail } from '../hooks/usePersonDetail'
import { useAuth } from '../../../context/AuthContext'
import { useDeacon, usePerson } from '../../../hooks/usePeople'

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
  vi.mocked(useAuth).mockReturnValue({
    hasPermission: () => true,
    user: { userId: 'u2' },
  } as never)
  vi.mocked(usePerson).mockReturnValue({ data: person, isLoading: false } as never)
  vi.mocked(useDeacon).mockReturnValue({ data: undefined, isLoading: false } as never)
})

describe('usePersonDetail hook slots across entity routes', () => {
  it('uses the deacon mutations after rerendering from a member route, with no member state bled over', async () => {
    const { result, rerender } = renderHook(() => usePersonDetail())
    expect(result.current.updatePending).toBe(false)
    expect(result.current.deletePending).toBe(false)

    router.pathname = '/deacons/7'
    router.params = { id: '7' }
    vi.mocked(useDeacon).mockReturnValue({ data: { ...person, id: 7 }, isLoading: false } as never)
    rerender()

    expect(result.current.isDeacon).toBe(true)
    expect(result.current.updatePending).toBe(false)
    expect(result.current.deletePending).toBe(false)

    act(() => result.current.openEdit())
    await act(() => result.current.handleEdit({ preventDefault: vi.fn() } as never))
    expect(mutations.deaconUpdate).toHaveBeenCalled()
    expect(mutations.personUpdate).not.toHaveBeenCalled()

    act(() => result.current.setDeleteTarget(true))
    await act(() => result.current.handleDelete())
    expect(mutations.deaconDelete).toHaveBeenCalled()
    expect(mutations.personDelete).not.toHaveBeenCalled()
  })
})

describe('usePersonDetail back navigation', () => {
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

describe('usePersonDetail derived fields', () => {
  it('detects self, initials, full name, age, and contact fallbacks', () => {
    vi.mocked(useAuth).mockReturnValue({
      hasPermission: () => true,
      user: { userId: 'u1' },
    } as never)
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
