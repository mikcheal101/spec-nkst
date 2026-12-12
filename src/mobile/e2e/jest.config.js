/**
 * Jest harness for the Detox E2E specs in this directory.
 *
 * The unit config (src/mobile/jest.config.js) intentionally ignores e2e/.
 * The Detox CLI uses this config when the spec is run with:
 *
 *   detox test --configuration ios.sim.debug \
 *     --config e2e/jest.config.js e2e/<spec>.e2e.js
 *
 * @type {import('@jest/types').Config.InitialOptions}
 */
module.exports = {
  rootDir: '..',
  testMatch: ['<rootDir>/e2e/**/*.e2e.js'],
  // Device install/launch on the Intel simulator host needs more than the
  // 120 s Detox template default: the first bundle load alone is ~12 s and
  // the app handshake follows it.
  testTimeout: 300000,
  maxWorkers: 1,
  globalSetup: 'detox/runners/jest/globalSetup',
  globalTeardown: 'detox/runners/jest/globalTeardown',
  reporters: ['detox/runners/jest/reporter'],
  testEnvironment: 'detox/runners/jest/testEnvironment',
  verbose: true,
};
