/*
 * Tailwind/NativeWind configuration for task T005 (FR-122 layout).
 * Source of truth for literal values: `src/theme/tokens.ts`.
 * Keep the `colors`/`spacing` values below in sync with those tokens.
 * Style gate (T060 verifies): this config must load via plain `node require`
 * and every screen/component file must fall under the `content` globs so
 * there are no unstyled screens.
 *
 * The NativeWind preset is resolved lazily so this config also loads before
 * `npm install` (T060 re-verifies with dependencies installed).
 */
let nativewindPreset = {};
try {
  nativewindPreset = require('nativewind/preset');
} catch {
  nativewindPreset = {};
}

/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ['./App.tsx', './src/**/*.{js,jsx,ts,tsx}'],
  presets: [nativewindPreset],
  theme: {
    extend: {
      colors: {
        surface: '#fff',
        surfaceMuted: '#f9f9f9',
        line: '#ccc',
        textSecondary: '#666',
        primary: '#0066ff',
        switchThumb: '#f0f0f0',
        switchTrack: '#e0e0e0',
        // T101: `error` mirrors the canonical token in
        // `src/theme/tokens.ts` (`#B00020`; `#FF0000` fails WCAG 1.4.3 on
        // white). Keep the two in sync on change.
        error: '#B00020',
        onPrimary: '#fff',
      },
      spacing: {
        screen: 20,
        group: 15,
        button: 12,
        titleGap: 10,
        control: 8,
        labelGap: 5,
      },
      borderRadius: {
        control: 4,
      },
      fontSize: {
        title: 24,
        message: 18,
        body: 16,
      },
    },
  },
  plugins: [],
};
