import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

import { SearchableTable } from './ChurchDetailAdminTable'

const rows = [
  { id: 1, name: 'Grace Fellowship', status: 'ACTIVE' },
  { id: 2, name: 'Hope Chapel', status: 'ACTIVE' },
]

function renderTable() {
  return render(
    <SearchableTable
      data={rows}
      columns={[
        { key: 'name', header: 'Name' },
        { key: 'status', header: 'Status' },
      ]}
      searchKeys={['name']}
      searchPlaceholder="Search assignments…"
    />,
  )
}

describe('SearchableTable search clear (keyboard access)', () => {
  it('exposes the clear button without a negative tab index', async () => {
    const user = userEvent.setup()
    renderTable()
    await user.type(screen.getByPlaceholderText('Search assignments…'), 'Grace')
    const clear = screen.getByRole('button', { name: 'Clear search' })
    expect(clear).not.toHaveAttribute('tabindex')
  })

  it('reaches the clear button with Tab and clears the filter with Enter', async () => {
    const user = userEvent.setup()
    renderTable()
    const input = screen.getByPlaceholderText('Search assignments…')
    await user.type(input, 'Grace')
    expect(screen.queryByText('Hope Chapel')).not.toBeInTheDocument()

    // The input holds focus after typing; one Tab stop must land on clear.
    await user.tab()
    const clear = screen.getByRole('button', { name: 'Clear search' })
    expect(clear).toHaveFocus()

    await user.keyboard('{Enter}')
    expect(screen.getByText('Hope Chapel')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Clear search' })).not.toBeInTheDocument()
  })
})
