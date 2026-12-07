import { expect, type Locator } from '@playwright/test'

/**
 * T005 — primary-button token acceptance helper (contracts/button-surface.md).
 *
 * Every primary/blue CTA must render a white foreground (`#FFFFFF`) on a solid
 * brand fill in default, hover, keyboard-focus and disabled states, with the
 * disabled state keeping the same hues at reduced opacity and a `not-allowed`
 * cursor. Helpers take the Playwright `locator` as a parameter and never
 * hardcode app URLs, so specs stay portable across baseURL configurations.
 */

/** WCAG 2.1 AA minimum contrast for normal text (contracts/button-surface.md). */
export const WCAG_AA_NORMAL_TEXT_RATIO = 4.5

/**
 * Near-white rendering tolerance: every foreground channel must be >= 248.
 * Headless browsers may render pure `#FFFFFF` text a few levels off-white
 * because of sub-pixel antialiasing against the brand fill, so exact `#FFFFFF`
 * equality would be flaky; anything at or above 248 is visually white.
 */
export const WHITE_CHANNEL_MINIMUM = 248

export interface Rgba {
  r: number
  g: number
  b: number
  a: number
}

/** Parse the `rgb()/rgba()` strings `getComputedStyle` returns (plus hex fallback). */
export function parseCssColor(css: string): Rgba {
  const rgb = css.match(/rgba?\(\s*([^)]+)\)/i)
  if (rgb) {
    const parts = rgb[1].split(',').map((part) => part.trim())
    return {
      r: Number(parts[0]),
      g: Number(parts[1]),
      b: Number(parts[2]),
      a: parts.length > 3 ? Number(parts[3]) : 1,
    }
  }
  const hex = css.trim().replace(/^#/, '')
  const full = hex.length === 3 ? hex.split('').map((ch) => ch + ch).join('') : hex.slice(0, 6)
  const value = Number.parseInt(full, 16)
  return { r: (value >> 16) & 255, g: (value >> 8) & 255, b: value & 255, a: 1 }
}

/** Relative luminance of an sRGB color per the WCAG 2.1 contrast definition. */
export function relativeLuminance(color: Rgba): number {
  const linear = [color.r, color.g, color.b].map((channel) => {
    const srgb = channel / 255
    return srgb <= 0.03928 ? srgb / 12.92 : ((srgb + 0.055) / 1.055) ** 2.4
  })
  return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
}

/**
 * WCAG contrast ratio of two luminances. Argument order does not matter: the
 * lighter luminance is always the numerator, so callers cannot invert it.
 */
export function contrastRatio(first: number, second: number): number {
  const [hi, lo] = first >= second ? [first, second] : [second, first]
  return (hi + 0.05) / (lo + 0.05)
}

/**
 * Contrast ratio of two CSS colors. A translucent foreground is first
 * alpha-composited over the background (the standard treatment for
 * reduced-opacity disabled text) before the luminances are compared.
 */
export function contrastRatioOfColors(foreground: string, background: string): number {
  const fg = parseCssColor(foreground)
  const bg = parseCssColor(background)
  const blended: Rgba = {
    r: fg.r * fg.a + bg.r * (1 - fg.a),
    g: fg.g * fg.a + bg.g * (1 - fg.a),
    b: fg.b * fg.a + bg.b * (1 - fg.a),
    a: 1,
  }
  return contrastRatio(relativeLuminance(blended), relativeLuminance(bg))
}

/** True when every channel is within the documented near-white tolerance. */
export function isNearWhite(css: string): boolean {
  const color = parseCssColor(css)
  return (
    color.r >= WHITE_CHANNEL_MINIMUM &&
    color.g >= WHITE_CHANNEL_MINIMUM &&
    color.b >= WHITE_CHANNEL_MINIMUM
  )
}

export interface ButtonColors {
  foreground: string
  background: string
}

/**
 * Read the effective button colors. `background-color` may be translucent, so
 * the first fully-opaque ancestor fill is used as the effective background,
 * falling back to white when every ancestor is transparent. Primary buttons
 * carry their own opaque brand fill, so the walk normally stops at the button.
 */
export async function readButtonColors(button: Locator): Promise<ButtonColors> {
  return button.evaluate((element) => {
    const foreground = window.getComputedStyle(element).color
    let background = 'rgb(255, 255, 255)'
    let node: Element | null = element
    while (node) {
      const candidate = window.getComputedStyle(node).backgroundColor
      const alpha = Number(candidate.split(',').pop()?.replace(')', '').trim() ?? '1')
      if (!Number.isNaN(alpha) && alpha >= 0.99) {
        background = candidate
        break
      }
      node = node.parentElement
    }
    return { foreground, background }
  })
}

export interface ButtonStateSnapshot extends ButtonColors {
  ratio: number
}

async function snapshotState(
  button: Locator,
  label: string,
  minimum: number,
): Promise<ButtonStateSnapshot> {
  const colors = await readButtonColors(button)
  const ratio = contrastRatioOfColors(colors.foreground, colors.background)
  expect(
    ratio,
    `${label} button contrast ${ratio.toFixed(2)}:1 is below ${minimum}:1 ` +
      `(fg ${colors.foreground} on bg ${colors.background})`,
  ).toBeGreaterThanOrEqual(minimum)
  expect(
    isNearWhite(colors.foreground),
    `${label} button foreground ${colors.foreground} is not white`,
  ).toBe(true)
  return { ...colors, ratio }
}

/** Assert default-state contrast meets WCAG 2.1 AA for normal text. */
export async function expectButtonDefaultContrast(
  button: Locator,
  minimum = WCAG_AA_NORMAL_TEXT_RATIO,
): Promise<ButtonStateSnapshot> {
  return snapshotState(button, 'default', minimum)
}

/** Assert the foreground stays (near-)white across default, hover and keyboard focus. */
export async function expectButtonWhiteForeground(button: Locator): Promise<void> {
  const initial = await readButtonColors(button)
  expect(
    isNearWhite(initial.foreground),
    `default button foreground ${initial.foreground} is not white`,
  ).toBe(true)

  await button.hover()
  const hovered = await readButtonColors(button)
  expect(
    isNearWhite(hovered.foreground),
    `hover button foreground ${hovered.foreground} is not white`,
  ).toBe(true)

  await button.focus()
  const focused = await readButtonColors(button)
  expect(
    isNearWhite(focused.foreground),
    `keyboard-focus button foreground ${focused.foreground} is not white`,
  ).toBe(true)
}

/**
 * Assert the disabled surface: `disabled` (or `aria-disabled`) with the same
 * white foreground hue at reduced opacity (`opacity` < 1 or translucent
 * foreground alpha) and a `not-allowed` cursor — never blue-on-blue or
 * outline-only.
 */
export async function expectDisabledButtonSurface(button: Locator): Promise<void> {
  const state = await button.evaluate((element) => {
    const style = window.getComputedStyle(element)
    return {
      disabled: (element as HTMLButtonElement).disabled,
      ariaDisabled: element.getAttribute('aria-disabled'),
      cursor: style.cursor,
      opacity: Number.parseFloat(style.opacity || '1'),
      foreground: style.color,
    }
  })

  expect(
    state.disabled || state.ariaDisabled === 'true',
    'disabled button must be disabled or aria-disabled',
  ).toBe(true)
  expect(
    isNearWhite(state.foreground),
    `disabled button foreground ${state.foreground} does not keep the white hue`,
  ).toBe(true)
  const reduced = state.opacity < 1 || parseCssColor(state.foreground).a < 1
  expect(reduced, 'disabled button must render at reduced opacity').toBe(true)
  expect(state.cursor, 'disabled button cursor').toBe('not-allowed')
}

/** Assert icons inside the button inherit the button foreground (no hard-coded blue). */
export async function expectButtonIconInheritsForeground(button: Locator): Promise<void> {
  const { foreground, icons } = await button.evaluate((element) => ({
    foreground: window.getComputedStyle(element).color,
    icons: Array.from(element.querySelectorAll('svg')).map((svg) =>
      window.getComputedStyle(svg).color,
    ),
  }))
  for (const color of icons) {
    expect(color, `button icon color ${color} does not match foreground ${foreground}`).toBe(
      foreground,
    )
  }
}

export interface PrimaryButtonSurfaceOptions {
  /** Minimum contrast ratio; defaults to WCAG 2.1 AA for normal text. */
  minimum?: number
  /** Check icon inheritance; defaults to true. */
  checkIcons?: boolean
}

/**
 * Full token acceptance for one primary button: disabled buttons get the
 * disabled-surface checks (plus a contrast read, composited for translucency),
 * while enabled buttons are checked for contrast + white foreground in the
 * default, hover and keyboard-focus states, then icon inheritance.
 */
export async function expectPrimaryButtonSurface(
  button: Locator,
  options: PrimaryButtonSurfaceOptions = {},
): Promise<void> {
  const minimum = options.minimum ?? WCAG_AA_NORMAL_TEXT_RATIO
  const isDisabled = await button.evaluate(
    (element) =>
      (element as HTMLButtonElement).disabled ||
      element.getAttribute('aria-disabled') === 'true',
  )

  if (isDisabled) {
    await expectDisabledButtonSurface(button)
    await expectButtonDefaultContrast(button, minimum)
    return
  }

  await snapshotState(button, 'default', minimum)
  await button.hover()
  await snapshotState(button, 'hover', minimum)
  await button.focus()
  await snapshotState(button, 'keyboard-focus', minimum)
  if (options.checkIcons ?? true) await expectButtonIconInheritsForeground(button)
}
