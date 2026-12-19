import { useState } from 'react'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemberBaptismFields } from '../components/MemberBaptismFields'
import { emptyMemberForm } from '../types'
import type { MemberFormData } from '../types'

function Harness({ initial }: { initial?: Partial<MemberFormData> }) {
  const [form, setForm] = useState<MemberFormData>({ ...emptyMemberForm, ...initial })
  return <MemberBaptismFields form={form} setForm={setForm} t={(key: string) => key} />
}

function renderAt375(initial?: Partial<MemberFormData>) {
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: 375 })
  return render(
    <div style={{ width: 375 }}>
      <Harness initial={initial} />
    </div>,
  )
}

function registerToggleStructureCases() {
  it('renders exactly one toggle switch', () => {
    renderAt375()
    expect(screen.getAllByRole('switch')).toHaveLength(1)
  })

  it('has no layered checkbox under the switch', () => {
    renderAt375()
    expect(screen.queryAllByRole('checkbox')).toHaveLength(0)
  })
}

function registerToggleLayoutCases() {
  it('keeps the switch itself visible instead of screen-reader-only', () => {
    renderAt375()
    const toggle = screen.getByRole('switch', { name: /baptis/i })
    expect(toggle).not.toHaveClass('sr-only')
    expect(toggle).toBeVisible()
  })

  it('aligns the label cleanly with the switch', () => {
    renderAt375()
    const toggle = screen.getByRole('switch', { name: /baptis/i })
    const row = toggle.closest('label') as HTMLElement | null
    expect(row).not.toBeNull()
    expect(row!.className).toMatch(/items-center/)
    expect(screen.getByText('Baptised')).toBeInTheDocument()
  })
}

function registerToggleReadabilityCases() {
  it('offers a 44px minimum touch target', () => {
    renderAt375()
    const toggle = screen.getByRole('switch', { name: /baptis/i })
    const target = toggle.closest('label') as HTMLElement
    const tallEnough =
      target.className.includes('min-h-[44px]') ||
      target.getBoundingClientRect().height >= 44
    expect(tallEnough).toBe(true)
  })

  it('uses AA-readable text tokens with no faint status copy', () => {
    renderAt375()
    const name = screen.getByText('Baptised')
    const status = screen.getByText(/communicant member/i)
    for (const el of [name, status]) {
      expect(el.className).toMatch(/text-ink/)
      expect(el.className).not.toMatch(/ink-muted/)
    }
  })
}

function registerToggleInteractionCases() {
  it('contains zero raw emojis', () => {
    const { container } = renderAt375()
    expect(container.textContent ?? '').not.toMatch(/\p{Extended_Pictographic}/u)
  })

  it('toggles reliably by pointer and keyboard at 375px', async () => {
    const user = userEvent.setup()
    renderAt375()
    expect(document.body.scrollWidth).toBeLessThanOrEqual(document.body.clientWidth)
    const toggle = screen.getByRole('switch', { name: /baptis/i })
    expect(toggle).toHaveAttribute('aria-checked', 'false')
    await user.click(toggle)
    expect(toggle).toHaveAttribute('aria-checked', 'true')
    expect(screen.getByText('Baptism Details')).toBeInTheDocument()
    toggle.focus()
    await user.keyboard(' ')
    expect(toggle).toHaveAttribute('aria-checked', 'false')
    expect(screen.queryByText('Baptism Details')).not.toBeInTheDocument()
  })
}

describe('MemberBaptismFields single toggle (US5, T049)', () => {
  registerToggleStructureCases()
  registerToggleLayoutCases()
  registerToggleReadabilityCases()
  registerToggleInteractionCases()
})
