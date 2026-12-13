import { act, renderHook } from '@testing-library/react'
import type { RefObject } from 'react'
import toast from 'react-hot-toast'
import { useMemberFormState } from './members/useMemberFormState'
import { useMemberRowActions } from './members/useMemberRowActions'
import type { Person } from './members/memberTypes'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

const shared = vi.hoisted(() => ({ deleteAsync: vi.fn(), adminAsync: vi.fn() }))

vi.mock('react-hot-toast', () => ({ default: { success: vi.fn(), error: vi.fn() } }))
vi.mock('../hooks/usePeople', () => ({
  useDeletePerson: () => ({ mutateAsync: shared.deleteAsync, isPending: false }),
  useMakeChurchAdmin: () => ({ mutateAsync: shared.adminAsync, isPending: false }),
}))

const person: Person = {
  id: 7, firstName: 'Ada', lastName: 'Lovelace', gender: 'Female',
  isBaptised: false, church: { id: 2, name: 'Grace', address: '1 Grace Way' },
}

function formHook() {
  const ref = { current: null } as RefObject<HTMLDivElement | null>
  return renderHook(() => useMemberFormState(ref, 'member-dialog-title'))
}

beforeEach(() => {
  vi.clearAllMocks()
})

describe('useMemberFormState opener defaults', () => {
  it('opens a pristine create form without an opener element', () => {
    const { result } = formHook()
    act(() => { result.current.openCreate() })
    expect(result.current.showForm).toBe(true)
    expect(result.current.editing).toBeNull()
    expect(result.current.form.firstName).toBe('')
    expect(result.current.dialogOpenerRef.current).toBeNull()
    expect(result.current.isFormDirty()).toBe(false)
  })

  it('opens an edit form without an opener element and keeps the church', () => {
    const { result } = formHook()
    act(() => { result.current.openEdit(person) })
    expect(result.current.editing?.id).toBe(7)
    expect(result.current.selectedChurch?.name).toBe('Grace')
    expect(result.current.dialogOpenerRef.current).toBeNull()
    act(() => { result.current.setForm({ ...result.current.form, firstName: 'Augusta' }) })
    expect(result.current.isFormDirty()).toBe(true)
  })
})

describe('useMemberRowActions empty-target guards', () => {
  it('ignores delete and admin confirms with no target selected', async () => {
    const { result } = renderHook(() => useMemberRowActions())
    await act(async () => {
      await result.current.handleDelete()
      await result.current.handleMakeAdmin()
    })
    expect(shared.deleteAsync).not.toHaveBeenCalled()
    expect(shared.adminAsync).not.toHaveBeenCalled()
    expect(vi.mocked(toast.error)).not.toHaveBeenCalled()
  })
})
