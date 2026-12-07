import fs from 'node:fs'
import path from 'node:path'
import { render, screen } from '@testing-library/react'
import { buttonBase, buttonSizes, buttonVariants } from './primitives'

/**
 * T010 — US1 button-contrast component tests (contracts/button-surface.md).
 *
 * The primary token must render a white foreground (#FFFFFF) on the solid
 * brand fill in default, hover, active, focus-visible, and disabled
 * (reduced-opacity) states — never blue-on-blue, never outline-only.
 * jsdom cannot resolve Tailwind utilities to computed colors, so these tests
 * assert the token contract at its two enforceable layers:
 *  1. the `buttonVariants.primary`/`buttonBase` class strings, and
 *  2. the `--color-on-accent` value in `src/styles/theme.css` that every
 *     `text-on-accent` call site (and the legacy `.btn-primary` path)
 *     resolves to at runtime.
 */

const THEME_CSS_PATH = path.resolve(process.cwd(), 'src/styles/theme.css')

function themeToken(name: string): string {
  const css = fs.readFileSync(THEME_CSS_PATH, 'utf8')
  const entry = (css.match(/--[a-z-]+:\s*[^;]+;/g) ?? []).find((line) =>
    line.startsWith(`${name}:`),
  )
  if (!entry) throw new Error(`token ${name} not found in theme.css`)
  return entry
    .slice(name.length + 1)
    .trim()
    .replace(/;$/, '')
    .toLowerCase()
}

/** Foreground utilities that resolve to #FFFFFF per theme.css. */
const WHITE_FOREGROUND_UTILITIES = ['text-ink-inverse', 'text-white']

function primaryHasWhiteForeground(): boolean {
  return WHITE_FOREGROUND_UTILITIES.some((utility) =>
    buttonVariants.primary.split(/\s+/).includes(utility),
  )
}

describe('primitives buttonVariants.primary (US1 white-foreground token)', () => {
  it('renders white text on the solid brand fill by default', () => {
    expect(buttonVariants.primary).toContain('bg-accent')
    expect(primaryHasWhiteForeground()).toBe(true)
  })

  it('keeps the white foreground on hover and active fills', () => {
    expect(buttonVariants.primary).toContain('hover:bg-accent-hover')
    expect(buttonVariants.primary).toContain('active:bg-accent-strong')
    expect(primaryHasWhiteForeground()).toBe(true)
  })

  it('never uses a blue foreground utility (no blue-on-blue)', () => {
    const foregroundUtilities = buttonVariants.primary
      .split(/\s+/)
      .filter((token) => token.startsWith('text-') || token.includes(':text-'))
    for (const token of foregroundUtilities) {
      expect(token).not.toMatch(/text-(accent|accent-strong|info|nav)\b/)
    }
    expect(primaryHasWhiteForeground()).toBe(true)
  })

  it('resolves the on-accent token to white in theme.css (the runtime defect path)', () => {
    expect(themeToken('--color-on-accent')).toMatch(/^#(?:fff|ffffff)$/)
  })

  it('leaves the pinned brand fill untouched (design-system.spec compatibility)', () => {
    expect(themeToken('--color-accent')).toBe('#0284c7')
  })
})

describe('primitives buttonBase (US1 focus + disabled states)', () => {
  it('exposes a visible keyboard-focus indicator', () => {
    expect(buttonBase).toContain('focus-visible:ring-2')
    expect(buttonBase).toContain('focus-visible:ring-accent')
  })

  it('keeps the same fill at reduced opacity with a not-allowed cursor when disabled', () => {
    expect(buttonBase).toContain('disabled:opacity-55')
    expect(buttonBase).toContain('disabled:cursor-not-allowed')
  })
})

function PrimaryButton({
  disabled,
  label,
}: {
  disabled?: boolean
  label: string
}) {
  return (
    <button
      type="button"
      disabled={disabled}
      className={`${buttonBase} ${buttonVariants.primary} ${buttonSizes.md}`}
    >
      <svg
        viewBox="0 0 24 24"
        width={14}
        height={14}
        fill="none"
        stroke="currentColor"
        aria-hidden="true"
      >
        <path d="M12 5v14" />
      </svg>
      {label}
    </button>
  )
}

describe('rendered primary button states (US1)', () => {
  it('renders the default state with the white-foreground solid fill', () => {
    render(<PrimaryButton label="Save changes" />)
    const button = screen.getByRole('button', { name: 'Save changes' })
    expect(button).toHaveClass('bg-accent')
    const whiteUtility = WHITE_FOREGROUND_UTILITIES.find((utility) =>
      buttonVariants.primary.split(/\s+/).includes(utility),
    )
    expect(whiteUtility).toBeDefined()
    expect(button).toHaveClass(whiteUtility as string)
  })

  it('keeps the fill and white foreground at reduced opacity when disabled', () => {
    render(<PrimaryButton label="Saving" disabled />)
    const button = screen.getByRole('button', { name: 'Saving' })
    expect(button).toBeDisabled()
    expect(button).toHaveClass('bg-accent')
    expect(button).toHaveClass('disabled:opacity-55')
    expect(button).toHaveClass('disabled:cursor-not-allowed')
    expect(button).not.toHaveClass('btn-outline')
  })

  it('shows a focus ring when keyboard-focused', () => {
    render(<PrimaryButton label="Focusable action" />)
    const button = screen.getByRole('button', { name: 'Focusable action' })
    button.focus()
    expect(button).toHaveFocus()
    expect(button).toHaveClass('focus-visible:ring-2')
    expect(button).toHaveClass('focus-visible:ring-accent')
  })

  it('lets icons inherit the button foreground (no hard-coded blue)', () => {
    render(<PrimaryButton label="Action with icon" />)
    const button = screen.getByRole('button', { name: 'Action with icon' })
    const icon = button.querySelector('svg')
    expect(icon).not.toBeNull()
    expect(icon?.getAttribute('stroke')).toBe('currentColor')
    expect(icon?.getAttribute('fill')).not.toMatch(/#0ea5e9|#0284c7|#0369a1/i)
  })
})
