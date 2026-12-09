/**
 * Detox mobile E2E harness configuration for 019 member mobile onboarding.
 *
 * - Targets: one iOS simulator (iPhone) plus one Android emulator (Pixel), per
 *   quickstart prerequisites and the SC-001 reference device profile.
 * - E2E specs live in <rootDir>/e2e (*.e2e.js, see T036/T048/T057) and run via
 *   `detox test --configuration <ios.sim.debug | android.emu.debug>`.
 * - The app is Expo managed (no ios/android directories checked in); build
 *   commands produce the binaries via `expo run:ios` / `expo run:android`
 *   (expo-dev-client + prebuild). Update binaryPath if the scheme or flavour
 *   name differs from the defaults below.
 */
module.exports = {
  testRunner: {
    args: {
      $0: 'jest',
    },
    jest: {
      setupTimeout: 120000,
    },
  },

  artifacts: {
    rootDir: 'artifacts',
    plugins: {
      log: 'failing',
      screenshot: 'failing',
      video: 'none',
    },
  },

  behavior: {
    init: {
      exposeGlobals: true,
    },
  },

  apps: {
    'ios.debug': {
      type: 'ios.app',
      binaryPath:
        'ios/build/Build/Products/Debug-iphonesimulator/ChurchManagementSystem.app',
      build: 'npx expo run:ios --configuration Debug',
      launchArgs: {
        // Ignore Metro bundler traffic so Detox synchronization stays fast
        // on dev-client builds served over the network.
        detoxURLBlacklistRegex:
          '\\("http:\\/\\/.*:\\d+\\/.*","https:\\/\\/.*\\/.*"\\)',
      },
    },
    'android.debug': {
      type: 'android.apk',
      binaryPath: 'android/app/build/outputs/apk/debug/app-debug.apk',
      build: 'npx expo run:android --variant debug',
      launchArgs: {
        detoxURLBlacklistRegex:
          '\\("http:\\/\\/.*:\\d+\\/.*","https:\\/\\/.*\\/.*"\\)',
      },
    },
  },

  devices: {
    simulator: {
      type: 'ios.simulator',
      device: {
        type: 'iPhone 15',
      },
    },
    emulator: {
      type: 'android.emulator',
      device: {
        avdName: 'Pixel_6_API_34',
      },
    },
  },

  configurations: {
    'ios.sim.debug': {
      device: 'simulator',
      app: 'ios.debug',
    },
    'android.emu.debug': {
      device: 'emulator',
      app: 'android.debug',
    },
  },
};
