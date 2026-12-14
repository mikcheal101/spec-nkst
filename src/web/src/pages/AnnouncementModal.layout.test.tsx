import { render, screen } from '@testing-library/react'
import { AnnouncementFormDialog } from './AnnouncementDialogs'
import type { AnnouncementFormState } from './AnnouncementDialogs'

vi.mock('react-i18next', () => ({
  useTranslation: () => ({ t: (key: string) => key, i18n: { language: 'en', changeLanguage: vi.fn() } }),
}))

function renderModalAt375() {
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: 375 })
  const form: AnnouncementFormState = {
    title: 'Harvest thanksgiving',
    content: 'Join us for thanksgiving service.',
    priority: 'URGENT',
    expiresAt: '',
    rolesAllowed: ['ELDER'],
  }
  render(
    <div style={{ width: 375 }}>
      <AnnouncementFormDialog
        editing={null}
        form={form}
        roles={['ELDER', 'DEACON']}
        saving={false}
        setForm={() => undefined}
        onToggleRole={() => undefined}
        onSubmit={(e) => e.preventDefault()}
        onClose={() => undefined}
      />
    </div>,
  )
}

describe('Announcement modal layout at 375px (T023)', () => {
  it('keeps URGENT visible without clipping in a widened dialog', () => {
    renderModalAt375()
    const dialog = screen.getByRole('dialog')
    expect(dialog.className).toMatch(/max-w-(3xl|4xl|5xl)/)
    const urgent = screen.getByRole('radio', { name: 'URGENT' })
    expect(urgent.scrollWidth).toBeLessThanOrEqual(urgent.clientWidth)
    expect(urgent.className).not.toMatch(/shrink-0/)
  })

  it('separates the Priority grid from Expires At', () => {
    renderModalAt375()
    const group = screen.getByRole('radiogroup', { name: 'Priority' })
    const grid = group.closest('.grid') as HTMLElement | null
    expect(grid).not.toBeNull()
    expect(grid!.className).toMatch(/gap-6/)
  })

  it('renders the selected role chip as a solid accent chip', () => {
    renderModalAt375()
    const chip = screen.getByRole('button', { name: 'ELDER' })
    expect(chip).toHaveClass('active')
    expect(chip).toHaveClass('bg-accent-strong')
    expect(chip).toHaveClass('text-on-accent')
    expect(chip).toHaveClass('border-accent-strong')
  })
})
