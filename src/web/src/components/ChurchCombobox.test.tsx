import { beforeEach, describe, expect, it, vi } from 'vitest'
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ComponentProps } from 'react'

const { mockUseChurchSearch } = vi.hoisted(() => ({ mockUseChurchSearch: vi.fn() }))

vi.mock('../hooks/useChurches', () => ({
  useChurchSearch: mockUseChurchSearch,
}))

vi.mock('react-i18next', () => ({
  useTranslation: () => ({
    t: (key: string, options?: { count?: number }) =>
      options?.count === undefined ? key : `${key}:${options.count}`,
    i18n: { language: 'en', changeLanguage: vi.fn() },
  }),
}))

import ChurchCombobox from './ChurchCombobox'

const churches = [
  { id: 1, name: 'Grace Church', address: '1 Grace Way', parentChurch: { id: 9, name: 'Diocese North' } },
  { id: 2, name: 'Hope Chapel', address: '2 Hope Road', parentChurch: null },
  { id: 3, name: 'Faith Center', address: '3 Faith Lane', parentChurch: { id: 9, name: 'Diocese North' } },
]

function searchState(overrides: Record<string, unknown> = {}) {
  return {
    churches,
    totalElements: churches.length,
    isLoading: false,
    isError: false,
    error: null,
    hasNextPage: false,
    isFetchingNextPage: false,
    fetchNextPage: vi.fn(),
    refetch: vi.fn(),
    ...overrides,
  }
}

function renderCombobox(props: Partial<ComponentProps<typeof ChurchCombobox>> = {}) {
  const onChange = vi.fn()
  const utils = render(
    <ChurchCombobox
      value={null}
      selectedChurch={null}
      onChange={onChange}
      {...props}
    />,
  )
  return { ...utils, onChange }
}

beforeEach(() => {
  vi.clearAllMocks()
  mockUseChurchSearch.mockReturnValue(searchState())
})

describe('ChurchCombobox accessible combobox semantics', () => {
  it('renders a labelled combobox with the listbox collapsed by default', () => {
    renderCombobox({ required: true })

    const input = screen.getByRole('combobox', { name: /members\.churchSearch\.label/ })
    expect(input).toHaveAttribute('aria-expanded', 'false')
    expect(input).toHaveAttribute('aria-autocomplete', 'list')
    expect(input).toHaveAttribute('aria-controls')
    expect(input).not.toHaveAttribute('aria-activedescendant')
    expect(input).toBeRequired()
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
  })

  it('opens on focus and exposes listbox options with name, address and parent church', () => {
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    const listbox = screen.getByRole('listbox')
    expect(listbox).toBeInTheDocument()
    expect(screen.getAllByRole('option')).toHaveLength(3)
    expect(screen.getByText('Grace Church')).toBeInTheDocument()
    expect(screen.getByText('1 Grace Way')).toBeInTheDocument()
    expect(screen.getAllByText('Diocese North')).toHaveLength(2)
    expect(screen.getByRole('combobox')).toHaveAttribute('aria-expanded', 'true')
    expect(screen.getByText('members.churchSearch.total:3')).toBeInTheDocument()
  })

  it('marks visible focus on the container', () => {
    renderCombobox()
    const input = screen.getByRole('combobox')

    fireEvent.focus(input)
    expect(input.closest('[data-focused="true"]')).not.toBeNull()

    fireEvent.blur(input)
    expect(input.closest('[data-focused="true"]')).toBeNull()
  })
})

describe('ChurchCombobox keyboard interaction', () => {
  it('types a query, moves the active option with arrows, and selects with Enter', async () => {
    const user = userEvent.setup()
    const { onChange } = renderCombobox()
    const input = screen.getByRole('combobox')

    await user.click(input)
    await user.type(input, 'gra')

    expect(mockUseChurchSearch).toHaveBeenLastCalledWith(
      expect.objectContaining({ query: 'gra', enabled: true }),
    )

    fireEvent.keyDown(input, { key: 'ArrowDown' })
    expect(input.getAttribute('aria-activedescendant')).toMatch(/option-2$/)

    fireEvent.keyDown(input, { key: 'Enter' })

    expect(onChange).toHaveBeenCalledWith(churches[1])
    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
  })

  it('moves backwards with ArrowUp and wraps to the last option', () => {
    renderCombobox()
    const input = screen.getByRole('combobox')
    fireEvent.focus(input)

    fireEvent.keyDown(input, { key: 'ArrowUp' })

    expect(input.getAttribute('aria-activedescendant')).toMatch(/option-3$/)
  })

  it('closes on Escape without losing the typed query or the current selection', () => {
    renderCombobox({ value: 2, selectedChurch: churches[1] })
    const input = screen.getByRole('combobox')

    fireEvent.focus(input)
    fireEvent.keyDown(input, { key: 'Escape' })

    expect(screen.queryByRole('listbox')).not.toBeInTheDocument()
    expect(screen.getByText('Hope Chapel')).toBeInTheDocument()
  })

  it('selects an option on click', () => {
    const { onChange } = renderCombobox()
    fireEvent.focus(screen.getByRole('combobox'))

    fireEvent.click(screen.getByRole('option', { name: /Faith Center/ }))

    expect(onChange).toHaveBeenCalledWith(churches[2])
  })
})

describe('ChurchCombobox selection and clearing', () => {
  it('renders the selected church as an accessible chip while the query changes', async () => {
    const user = userEvent.setup()
    renderCombobox({ value: 1, selectedChurch: churches[0] })
    const input = screen.getByRole('combobox')

    expect(screen.getByLabelText('members.churchSearch.selected: Grace Church')).toBeInTheDocument()

    await user.click(input)
    await user.type(input, 'hope')

    expect(screen.getByLabelText('members.churchSearch.selected: Grace Church')).toBeInTheDocument()
    expect(mockUseChurchSearch).toHaveBeenLastCalledWith(
      expect.objectContaining({ query: 'hope' }),
    )
  })

  it('clears the selection and returns focus to the combobox', () => {
    const { onChange } = renderCombobox({ value: 1, selectedChurch: churches[0] })

    fireEvent.click(screen.getByRole('button', { name: 'members.churchSearch.clear' }))

    expect(onChange).toHaveBeenCalledWith(null)
    expect(screen.getByRole('combobox')).toHaveFocus()
  })

  it('shows a required error with aria-invalid and an alert', () => {
    renderCombobox({ required: true, error: 'members.churchRequired' })

    const input = screen.getByRole('combobox')
    expect(input).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByRole('alert')).toHaveTextContent('members.churchRequired')
  })
})

describe('ChurchCombobox result states', () => {
  it('announces loading', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ churches: [], isLoading: true }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    const status = screen.getByRole('status')
    expect(status).toHaveTextContent('members.churchSearch.loading')
    expect(status).toHaveAttribute('aria-live', 'polite')
    expect(screen.queryByText('members.churchSearch.endOfResults')).not.toBeInTheDocument()
  })

  it('withholds the scoped total until the current query resolves', () => {
    mockUseChurchSearch.mockReturnValue(
      searchState({ churches: [], totalElements: 0, isLoading: true }),
    )
    const loading = renderCombobox()
    fireEvent.focus(screen.getByRole('combobox'))
    expect(screen.queryByText('members.churchSearch.total:0')).not.toBeInTheDocument()
    loading.unmount()

    mockUseChurchSearch.mockReturnValue(
      searchState({ totalElements: 3, isPlaceholderData: true }),
    )
    const placeholder = renderCombobox()
    fireEvent.focus(screen.getByRole('combobox'))
    expect(screen.queryByText('members.churchSearch.total:3')).not.toBeInTheDocument()
    placeholder.unmount()

    mockUseChurchSearch.mockReturnValue(
      searchState({ totalElements: 3, isError: true, error: new Error('boom') }),
    )
    renderCombobox()
    fireEvent.focus(screen.getByRole('combobox'))
    expect(screen.queryByText('members.churchSearch.total:3')).not.toBeInTheDocument()
  })

  it('shows the empty state without inventing totals and announces it', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ churches: [], totalElements: 0 }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    expect(screen.getByText('scoping.noManagedChurches')).toBeInTheDocument()
    expect(screen.getByText('members.churchSearch.total:0')).toBeInTheDocument()
    const status = screen.getByRole('status')
    expect(status).toHaveTextContent('scoping.noManagedChurches')
    expect(status).toHaveAttribute('aria-live', 'polite')
    expect(screen.queryByText('members.churchSearch.endOfResults')).not.toBeInTheDocument()
  })

  it('politely announces the end of results without losing the query or selection', async () => {
    const user = userEvent.setup()
    renderCombobox({ value: 1, selectedChurch: churches[0] })
    const input = screen.getByRole('combobox')

    await user.click(input)
    await user.type(input, 'grace')

    const end = screen.getByRole('status')
    expect(end).toHaveTextContent('members.churchSearch.endOfResults')
    expect(end).toHaveAttribute('aria-live', 'polite')
    expect(input).toHaveValue('grace')
    expect(screen.getByLabelText('members.churchSearch.selected: Grace Church')).toBeInTheDocument()
    expect(mockUseChurchSearch).toHaveBeenLastCalledWith(
      expect.objectContaining({ query: 'grace' }),
    )
  })

  it('does not claim the end of results while another page remains', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ hasNextPage: true }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    expect(screen.getByRole('button', { name: 'members.churchSearch.loadMore' })).toBeInTheDocument()
    expect(screen.queryByText('members.churchSearch.endOfResults')).not.toBeInTheDocument()
  })

  it('shows an error with a retry action and announces it', () => {
    const refetch = vi.fn()
    mockUseChurchSearch.mockReturnValue(searchState({ churches: [], isError: true, error: new Error('boom'), refetch }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    expect(screen.getByText('members.churchSearch.error')).toBeInTheDocument()
    const status = screen.getByRole('status')
    expect(status).toHaveTextContent('members.churchSearch.error')
    expect(status).toHaveAttribute('aria-live', 'polite')
    fireEvent.click(screen.getByRole('button', { name: 'members.churchSearch.retry' }))
    expect(refetch).toHaveBeenCalled()
  })

  it('loads more pages without a fixed cap', () => {
    const fetchNextPage = vi.fn()
    mockUseChurchSearch.mockReturnValue(searchState({ hasNextPage: true, fetchNextPage }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))
    fireEvent.click(screen.getByRole('button', { name: 'members.churchSearch.loadMore' }))

    expect(fetchNextPage).toHaveBeenCalled()
  })

  it('disables loading more while the next page is in flight', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ hasNextPage: true, isFetchingNextPage: true }))
    renderCombobox()

    fireEvent.focus(screen.getByRole('combobox'))

    expect(screen.getByRole('button', { name: 'members.churchSearch.loadingMore' })).toBeDisabled()
  })

  it('does not search while disabled', () => {
    renderCombobox({ disabled: true })

    expect(mockUseChurchSearch).toHaveBeenCalledWith(
      expect.objectContaining({ enabled: false }),
    )
    expect(screen.getByRole('combobox')).toBeDisabled()
  })
})

describe('ChurchCombobox empty scope vs no results', () => {
  it('shows the no-managed-churches message only for an empty unqueried scope', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ churches: [], totalElements: 0 }))
    renderCombobox()
    fireEvent.focus(screen.getByRole('combobox'))
    expect(screen.getByText('scoping.noManagedChurches')).toBeInTheDocument()
    expect(screen.queryByText('members.churchSearch.noResults')).not.toBeInTheDocument()
  })

  it('shows the no-results message (not the no-managed message) when a query matches nothing', () => {
    mockUseChurchSearch.mockReturnValue(searchState({ churches: [], totalElements: 0 }))
    renderCombobox()
    const input = screen.getByRole('combobox')
    fireEvent.change(input, { target: { value: 'zzz' } })
    fireEvent.focus(input)
    expect(screen.getByText('members.churchSearch.noResults')).toBeInTheDocument()
    expect(screen.queryByText('scoping.noManagedChurches')).not.toBeInTheDocument()
  })
})
