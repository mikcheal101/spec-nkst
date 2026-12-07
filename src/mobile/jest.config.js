/**
 * Jest + React Native Testing Library configuration for 019 member mobile onboarding.
 *
 * - Runner: Jest (see R-08). Vitest is not used here; the repo harness standardises on Jest.
 * - Component tests: React Native Testing Library. Current RNTL versions (>=12.4)
 *   register Jest matchers automatically, so no setup file is required.
 * - Detox E2E specs live in <rootDir>/e2e (*.e2e.js, see T036/T048/T057) and are
 *   excluded here via testPathIgnorePatterns; they run under Detox, not Jest.
 * - Coverage thresholds enforce SC-012 (>=95% line and branch on in-scope code).
 *
 * @type {import('jest').Config}
 */
module.exports = {
  preset: 'jest-expo',

  testMatch: [
    '<rootDir>/src/**/__tests__/**/*.[jt]s?(x)',
    '<rootDir>/src/**/*.(test|spec).[jt]s?(x)',
  ],

  testPathIgnorePatterns: [
    '/node_modules/',
    '<rootDir>/e2e/',
  ],

  moduleFileExtensions: ['ts', 'tsx', 'js', 'jsx', 'json'],

  transformIgnorePatterns: [
    'node_modules/(?!(jest-)?react-native|@react-native(-community)?|expo|@expo|@react-navigation|react-native-safe-area-context|react-native-screens|@tanstack)',
  ],

  collectCoverageFrom: [
    'src/**/*.{ts,tsx}',
    '!src/**/*.d.ts',
    '!src/**/__tests__/**',
  ],

  coverageDirectory: '<rootDir>/coverage',

  coverageThreshold: {
    global: {
      branches: 95,
      functions: 95,
      lines: 95,
      statements: 95,
    },
  },
};
