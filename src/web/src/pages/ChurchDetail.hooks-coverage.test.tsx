import { render, fireEvent, renderHook, act } from '@testing-library/react'
import { focusablesIn, getLinkedAssigneeUserId, useModalFocus, useChurchActions } from './useChurchDetail'

const mockUpdateMut = vi.fn().mockResolvedValue(undefined)
const mockAssignMut = vi.fn().mockResolvedValue(undefined)
const mockChangeMut = vi.fn().mockResolvedValue(undefined)
const mockRemoveMut = vi.fn().mockResolvedValue(undefined)

vi.mock('../hooks/useChurches', () => ({
  useUpdateChurch: vi.fn(() => ({ mutateAsync: mockUpdateMut, isPending: false })),
  useAssignSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockAssignMut, isPending: false })),
  useChangeSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockChangeMut, isPending: false })),
  useRemoveSubChurchAdmin: vi.fn(() => ({ mutateAsync: mockRemoveMut, isPending: false })),
}))
vi.mock('../shared/utils/swal', () => ({
  showSuccessToast: vi.fn(),
  showErrorToast: vi.fn(),
}))

// Empty dialog. It has no focusable child.
function EmptyDialog({ onClose }: { onClose: () => void }) {
  const ref = useModalFocus(onClose)
  return <div ref={ref} data-testid="empty-dialog" tabIndex={-1} />
}

// Hook user with no dialog node. The ref stays detached.
function DetachedHook({ onClose }: { onClose: () => void }) {
  useModalFocus(onClose)
  return <div data-testid="detached" />
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUpdateMut.mockResolvedValue(undefined)
})

describe('useChurchDetail focus guards', () => {
  it('returns empty list for null root', () => {
    expect(focusablesIn(null)).toEqual([])
  })
  it('moves initial focus to dialog with no child', () => {
    const { getByTestId } = render(<EmptyDialog onClose={() => {}} />)
    expect(document.activeElement).toBe(getByTestId('empty-dialog'))
  })
  it('keeps focus on empty dialog on Tab', () => {
    const { getByTestId } = render(<EmptyDialog onClose={() => {}} />)
    const node = getByTestId('empty-dialog')
    fireEvent.keyDown(document, { key: 'Tab' })
    expect(document.activeElement).toBe(node)
  })
  it('ignores focus events with no dialog', () => {
    render(<DetachedHook onClose={() => {}} />)
    expect(() => fireEvent.focusIn(document.body)).not.toThrow()
  })
  it('pulls focus back to empty dialog', () => {
    const { getByTestId } = render(<EmptyDialog onClose={() => {}} />)
    const node = getByTestId('empty-dialog')
    node.blur()
    fireEvent.focusIn(document.body)
    expect(document.activeElement).toBe(node)
  })
})

describe('useChurchDetail linked user id', () => {
  it('returns id for valid link', () => {
    const person = { id: 1, userId: 42 } as any
    expect(getLinkedAssigneeUserId(person)).toBe(42)
  })
  it('returns null for non-positive link', () => {
    expect(getLinkedAssigneeUserId({ id: 2, userId: 0 } as any)).toBe(null)
  })
})

describe('useChurchDetail null church guards', () => {
  it('resolves at once with no church', async () => {
    const { result } = renderHook(() => useChurchActions(null, null))
    await act(async () => {
      await result.current.assignPosition('pastors', { id: 1 } as any)
      await result.current.assignAdmin({ id: 1 } as any, () => {})
      await result.current.changeAdmin({ id: 1 } as any, { assignmentId: 9 } as any, () => {})
      await result.current.removeAdmin({ assignmentId: 9 } as any, () => {})
      await result.current.editPosition('pastors', { id: 1, name: 'A' } as any)
      await result.current.removePosition('pastors', { id: 1, name: 'A' } as any)
    })
    expect(mockUpdateMut).not.toHaveBeenCalled()
    expect(mockAssignMut).not.toHaveBeenCalled()
  })
  it('removes holder when position list is missing', async () => {
    const spy = vi.spyOn(window, 'confirm').mockReturnValue(true)
    const church = { id: 1, name: 'Grace', address: 'Main' } as any
    const { result } = renderHook(() => useChurchActions(church, 1))
    await act(async () => {
      await result.current.removePosition('pastors', { id: 2, name: 'John' } as any)
    })
    expect(mockUpdateMut).toHaveBeenCalled()
    spy.mockRestore()
  })
})
