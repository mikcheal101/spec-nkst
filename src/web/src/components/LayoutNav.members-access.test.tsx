// Proves the /members nav item admits exactly the authority set the /members
// list route admits (App.tsx), in both directions: every list authority shows
// the nav item, and a principal without it sees no nav item. MEMBERS:READ is a
// detail authority only (GET /members/{id}); the list endpoint requires VIEW.

import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

const { mockAuthData } = vi.hoisted(() => ({
  mockAuthData: { user: null as any, logout: vi.fn(), loading: false },
}))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))
vi.mock('../context/AuthContext', () => ({ useAuth: () => mockAuthData }))
vi.mock('./GlobalSearch', () => ({ default: () => <input type="text" /> }))

import Layout from './Layout'

function renderWithPermissions(permissions: string[]) {
  mockAuthData.user = { username: 'u', permissions, churchId: '1', roles: ['ADMIN'] }
  return render(
    <MemoryRouter>
      <Layout>child</Layout>
    </MemoryRouter>,
  )
}

describe('/members nav matches the route authority set', () => {
  it.each(['MEMBERS:VIEW', 'can_view_members'])(
    'shows the members nav for the list authority %s',
    (permission) => {
      renderWithPermissions([permission])
      expect(screen.getAllByText('nav.members').length).toBeGreaterThanOrEqual(1)
    },
  )

  it.each(['MEMBERS:READ', 'can_read_members'])(
    'hides the members nav for the detail-only authority %s',
    (permission) => {
      renderWithPermissions([permission])
      expect(screen.queryByText('nav.members')).not.toBeInTheDocument()
    },
  )

  it('hides the members nav without any members authority', () => {
    renderWithPermissions(['AUDIT:READ'])
    expect(screen.queryByText('nav.members')).not.toBeInTheDocument()
  })
})
