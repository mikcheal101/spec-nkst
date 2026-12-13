import { render, screen } from '@testing-library/react'
import { SearchableTable } from './ChurchDetailAdminTable'

describe('SearchableTable empty span', () => {
  it('uses base span with no actions', () => {
    render(
      <SearchableTable
        data={[]}
        columns={[
          { key: 'name', header: 'Name' },
          { key: 'phone', header: 'Phone' },
          { key: 'email', header: 'Email' },
        ]}
        searchKeys={['name']}
        emptyMessage="No rows here"
      />,
    )
    const cell = screen.getByText('No rows here').closest('td')
    expect(cell?.getAttribute('colspan')).toBe('3')
  })
})
