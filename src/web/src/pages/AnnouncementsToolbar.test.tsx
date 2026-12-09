// Announcements toolbar extract test.
// Proves search input forwards keystrokes, the clear button resets the
// query, and the result count uses exact singular/plural copy.

import { render, screen, fireEvent } from '@testing-library/react'
import AnnouncementsToolbar from './AnnouncementsToolbar'

describe('AnnouncementsToolbar', () => {
  it('forwards keystrokes to the query state', () => {
    const setQuery = vi.fn()
    render(<AnnouncementsToolbar query="" setQuery={setQuery} filteredCount={4} />)
    fireEvent.change(screen.getByPlaceholderText(/search announcements/i), { target: { value: 'choir' } })
    expect(setQuery).toHaveBeenCalledWith('choir')
    expect(screen.getByText('4 announcements')).toBeInTheDocument()
  })

  it('clears the query via the clear button', () => {
    const setQuery = vi.fn()
    render(<AnnouncementsToolbar query="choir" setQuery={setQuery} filteredCount={1} />)
    fireEvent.click(screen.getByLabelText('Clear search'))
    expect(setQuery).toHaveBeenCalledWith('')
    expect(screen.getByText('1 announcement')).toBeInTheDocument()
  })

  it('hides the clear button when the query is empty', () => {
    render(<AnnouncementsToolbar query="" setQuery={vi.fn()} filteredCount={0} />)
    expect(screen.queryByLabelText('Clear search')).not.toBeInTheDocument()
    expect(screen.getByText('0 announcements')).toBeInTheDocument()
  })
})
