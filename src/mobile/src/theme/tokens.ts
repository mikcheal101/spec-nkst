/*
 * Mobile design tokens for task T010 (FR-005, research R-04).
 * This file is the single home for colors, spacing, radius, and type sizes.
 * T016/T017 relocate file-local magic values to these tokens.
 * No screen or component declares a literal color or size outside this file.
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
} as const;

export const typography = {
  title: 24,
  message: 18,
  body: 16,
} as const;
