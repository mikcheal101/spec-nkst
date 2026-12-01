import { beforeEach, describe, expect, it, vi } from 'vitest'
import { act, renderHook } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import {
  useDeleteAnnouncement,
  useDeleteEvent,
  useUpdateEvent,
} from './useAnnouncements'

vi.mock('../services/api', () => ({
  announcementApi: {
    list: vi.fn(),
    listEvents: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    delete: vi.fn(),
    createEvent: vi.fn(),
    updateEvent: vi.fn(),
    deleteEvent: vi.fn(),
  },
}))

import { announcementApi } from '../services/api'

function createWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={qc}>{children}</QueryClientProvider>
  )
  return { qc, Wrapper }
}

beforeEach(() => {
  vi.clearAllMocks()
})

describe('announcement deletion', () => {
  it('deletes an announcement and invalidates announcements plus dashboard counters', async () => {
    const { qc, Wrapper } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    vi.mocked(announcementApi.delete).mockResolvedValueOnce({ data: { id: 'a1' } })

    const { result } = renderHook(() => useDeleteAnnouncement(), { wrapper: Wrapper })
    await act(async () => { await result.current.mutateAsync('a1') })

    expect(announcementApi.delete).toHaveBeenCalledWith('a1')
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['announcements'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })
})

describe('event mutations', () => {
  it('updates an event and invalidates events plus dashboard counters', async () => {
    const { qc, Wrapper } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    vi.mocked(announcementApi.updateEvent).mockResolvedValueOnce({ data: { id: 'e1' } })

    const { result } = renderHook(() => useUpdateEvent(), { wrapper: Wrapper })
    await act(async () => {
      await result.current.mutateAsync({ id: 'e1', data: { title: 'Updated' } })
    })

    expect(announcementApi.updateEvent).toHaveBeenCalledWith('e1', { title: 'Updated' })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['events'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })

  it('deletes an event and invalidates events plus dashboard counters', async () => {
    const { qc, Wrapper } = createWrapper()
    const invalidate = vi.spyOn(qc, 'invalidateQueries')
    vi.mocked(announcementApi.deleteEvent).mockResolvedValueOnce({ data: { id: 'e1' } })

    const { result } = renderHook(() => useDeleteEvent(), { wrapper: Wrapper })
    await act(async () => { await result.current.mutateAsync('e1') })

    expect(announcementApi.deleteEvent).toHaveBeenCalledWith('e1')
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['events'] })
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['dashboard', 'counters'] })
  })
})
