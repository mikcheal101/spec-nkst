/*
 * Mobile design tokens for task T010 (FR-005, research R-04).
 * This file is the single home for colors, spacing, radius, and type sizes.
 * T016/T017 relocate file-local magic values to these tokens.
 * No screen or component declares a literal color or size outside this file.
 * Group A (P0-1): navy ink, darkened cyan accent, semantic + badge/tag fills,
 * extended radius, caption size, and font stack. All prior values unchanged.
 */

export const colors = {
  surface: '#fff',
  surfaceMuted: '#f9f9f9',
  line: '#ccc',
  text: '#1a1a1a',
  textSecondary: '#666',
  primary: '#0066ff',
  switchThumb: '#f0f0f0',
  switchTrack: '#e0e0e0',
  error: '#B00020',
  onPrimary: '#fff',
  // Group A additions. Every entry above this line keeps its prior value.
  /** Navy ink for headers and brand surfaces (mirrors web --color-nav). */
  navy: '#0b2545',
  /**
   * Darkened cyan accent. Deliberately NOT #00AEEF (white body text on it is
   * ~2.5:1) and NOT #0284c7 (~4.1:1): this value holds ~5.9:1 for white 16px
   * text, satisfying WCAG 1.4.3 (4.5:1). Mirrors web --color-accent-strong.
   */
  accent: '#0369a1',
  /** Semantic text colors; each holds >= 4.5:1 on its *Bg fill and on white. */
  success: '#166534',
  successBg: '#dcfce7',
  warning: '#92400e',
  warningBg: '#fef3c7',
  /** Destructive action/text color. `error` above stays for form errors. */
  destructive: '#991b1b',
  destructiveBg: '#fee2e2',
  /** Info blue for the light-blue tag fill. */
  info: '#075985',
  infoBg: '#e0f2fe',
} as const;

export const spacing = {
  screen: 20,
  group: 15,
  button: 12,
  titleGap: 10,
  control: 8,
  labelGap: 5,
} as const;

export const radius = {
  control: 4,
  card: 16,
  sheet: 24,
  pill: 999,
} as const;

export const typography = {
  title: 24,
  message: 18,
  body: 16,
  caption: 14,
} as const;

/** Badge/tag fills: green, amber, red-tint, and light-blue tag. */
export const badge = {
  success: colors.successBg,
  warning: colors.warningBg,
  danger: colors.destructiveBg,
  info: colors.infoBg,
} as const;

/** Font stack mirroring web --font-sans. */
export const fontFamily = {
  sans: "Inter, 'Plus Jakarta Sans', 'Segoe UI', Roboto, Oxygen, Ubuntu, Cantarell, sans-serif",
} as const;
