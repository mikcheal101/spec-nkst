import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import {
  ActionBar,
  Badge,
  ClearAction,
  Dropdown,
  FormField,
  Icon,
  Modal,
  StatusState,
  Table,
} from '../index'
import { inputBase } from '../../../shared/ui/primitives'

describe('FormField', () => {
  it('wires the label, hint, error, and required state', () => {
    render(
      <FormField label="Email" hint="Use your church email." error="Enter a valid email." required>
        {(control) => <input className={inputBase} {...control} />}
      </FormField>,
    )
    const input = screen.getByRole('textbox', { name: /email/i })
    expect(input).toBeRequired()
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(input).toHaveAccessibleDescription('Use your church email. Enter a valid email.')
  })

  it('omits invalid state when no error is present', () => {
    render(<FormField label="Phone">{(control) => <input {...control} />}</FormField>)
    const input = screen.getByRole('textbox', { name: 'Phone' })
    expect(input).not.toHaveAttribute('aria-invalid')
    expect(input).not.toHaveAttribute('aria-describedby')
  })
})

describe('ClearAction', () => {
  it('runs onClear from an accessible icon button', async () => {
    const user = userEvent.setup()
    const onClear = vi.fn()
    render(<ClearAction onClear={onClear} label="Clear search" />)
    await user.click(screen.getByRole('button', { name: 'Clear search' }))
    expect(onClear).toHaveBeenCalledOnce()
  })

  it('blocks activation when disabled', async () => {
    const user = userEvent.setup()
    const onClear = vi.fn()
    render(<ClearAction onClear={onClear} disabled />)
    await user.click(screen.getByRole('button', { name: 'Clear' }))
    expect(onClear).not.toHaveBeenCalled()
  })
})

describe('Dropdown', () => {
  it('opens a labelled menu and moves focus with the keyboard', async () => {
    const user = userEvent.setup()
    const items = [
      { id: 'view', label: 'View member', onSelect: vi.fn() },
      { id: 'remove', label: 'Remove member', onSelect: vi.fn(), danger: true },
    ]
    render(<Dropdown label="Member actions" items={items} />)
    const trigger = screen.getByRole('button', { name: 'Member actions' })
    await user.click(trigger)
    const menu = screen.getByRole('menu', { name: 'Member actions' })
    const entries = within(menu).getAllByRole('menuitem')
    await waitFor(() => expect(entries[0]).toHaveFocus())
    await user.keyboard('{ArrowDown}')
    expect(entries[1]).toHaveFocus()
    await user.keyboard('{Escape}')
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
    expect(trigger).toHaveFocus()
  })

  it('runs the selected item and closes the menu', async () => {
    const user = userEvent.setup()
    const onSelect = vi.fn()
    render(<Dropdown label="Actions" items={[{ id: 'one', label: 'Open record', onSelect }]} />)
    await user.click(screen.getByRole('button', { name: 'Actions' }))
    await user.click(screen.getByRole('menuitem', { name: 'Open record' }))
    expect(onSelect).toHaveBeenCalledOnce()
    expect(screen.queryByRole('menu')).not.toBeInTheDocument()
  })
})

describe('Modal', () => {
  it('exposes a labelled modal dialog and closes on Escape', async () => {
    const user = userEvent.setup()
    const onClose = vi.fn()
    render(
      <Modal open title="Edit profile" description="Update your contact details." onClose={onClose}>
        Body
      </Modal>,
    )
    const dialog = screen.getByRole('dialog', { name: 'Edit profile' })
    expect(dialog).toHaveAttribute('aria-modal', 'true')
    expect(dialog).toHaveAccessibleDescription('Update your contact details.')
    await waitFor(() =>
      expect(dialog).toContainElement(document.activeElement as HTMLElement),
    )
    await user.keyboard('{Escape}')
    expect(onClose).toHaveBeenCalledOnce()
  })
})

describe('Modal focus', () => {
  it('returns focus to the opener after close', async () => {
    const view = (open: boolean) => (
      <>
        <button type="button">Open</button>
        {open && (
          <Modal open title="Settings" onClose={() => {}}>
            Body
          </Modal>
        )}
      </>
    )
    const { rerender } = render(view(false))
    const opener = screen.getByRole('button', { name: 'Open' })
    opener.focus()
    rerender(view(true))
    await waitFor(() =>
      expect(screen.getByRole('dialog')).toContainElement(document.activeElement as HTMLElement),
    )
    rerender(view(false))
    expect(opener).toHaveFocus()
  })
})

describe('Modal dismissal', () => {
  it('closes on an overlay press unless dismissal is disabled', () => {
    const onClose = vi.fn()
    const { rerender } = render(
      <Modal open title="Settings" onClose={onClose}>
        Body
      </Modal>,
    )
    fireEvent.mouseDown(screen.getByRole('dialog').parentElement as HTMLElement)
    expect(onClose).toHaveBeenCalledOnce()
    rerender(
      <Modal open title="Settings" onClose={onClose} dismissOnOverlay={false}>
        Body
      </Modal>,
    )
    fireEvent.mouseDown(screen.getByRole('dialog').parentElement as HTMLElement)
    expect(onClose).toHaveBeenCalledOnce()
  })
})

describe('Table', () => {
  const columns = [
    { key: 'name', header: 'Name' },
    { key: 'role', header: 'Role', align: 'end' as const },
  ]
  const rows = [{ name: 'Ada', role: 'Clerk' }]

  it('renders a captioned table with scoped headers and rows', () => {
    render(<Table caption="Members" columns={columns} rows={rows} rowKey={(row) => row.name} />)
    expect(screen.getByRole('table', { name: 'Members' })).toBeInTheDocument()
    expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute('scope', 'col')
    expect(screen.getByRole('cell', { name: 'Ada' })).toBeInTheDocument()
  })

  it('renders a custom cell renderer', () => {
    const custom = [{ key: 'name', header: 'Name', render: (row: { name: string }) => <strong>{row.name}</strong> }]
    render(<Table caption="Members" columns={custom} rows={rows} rowKey={(row) => row.name} />)
    expect(screen.getByRole('cell')).toContainElement(screen.getByText('Ada'))
  })

  it('shows the loading state, then the empty state', () => {
    const { rerender } = render(
      <Table caption="Members" columns={columns} rows={[]} rowKey={(row) => row.name} loading />,
    )
    expect(screen.getByRole('status')).toHaveTextContent('Loading records')
    rerender(
      <Table caption="Members" columns={columns} rows={[]} rowKey={(row) => row.name} empty="No members yet" />,
    )
    expect(screen.getByText('No members yet')).toBeInTheDocument()
  })
})

describe('ActionBar and Badge', () => {
  it('groups actions in a labelled region', () => {
    render(
      <ActionBar label="Row actions">
        <button type="button">Edit</button>
      </ActionBar>,
    )
    const group = screen.getByRole('group', { name: 'Row actions' })
    expect(within(group).getByRole('button', { name: 'Edit' })).toBeInTheDocument()
  })

  it('renders badge tone classes and a decorative dot', () => {
    render(
      <Badge tone="success" dot>
        Active
      </Badge>,
    )
    const badge = screen.getByText('Active')
    expect(badge).toHaveClass('bg-success-surface')
    expect(badge.querySelector('[aria-hidden="true"]')).not.toBeNull()
  })
})

describe('Icon and StatusState', () => {
  it('marks icons decorative by default and meaningful when labelled', () => {
    const { container } = render(<Icon name="check" />)
    expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true')
    render(<Icon name="search" label="Search records" />)
    expect(screen.getByRole('img', { name: 'Search records' })).toBeInTheDocument()
  })

  it('announces errors as alerts with a recovery action', () => {
    render(
      <StatusState
        tone="error"
        title="Load failed"
        message="Try again."
        action={<button type="button">Retry</button>}
      />,
    )
    const alert = screen.getByRole('alert')
    expect(alert).toHaveTextContent('Load failed')
    expect(within(alert).getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })

  it('uses a polite live region for non-error states', () => {
    render(<StatusState title="No records" />)
    expect(screen.getByRole('status')).toHaveAttribute('aria-live', 'polite')
  })
})
