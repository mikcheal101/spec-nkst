#!/usr/bin/env node
/**
 * Deterministic Playwright browser pre-flight for the T105/T116/T118 release gate.
 *
 * The release gate must fail before it starts (or not at all), never midway through a
 * browser run because a cache was evicted or a runner image changed. This script:
 *
 *   ensure  install the release-gate browsers that are absent, install OS dependencies
 *           when the browser cache is already populated, then launch every browser once.
 *   verify  launch every release-gate browser without installing anything.
 *
 * Browser locations are resolved through `playwright install --dry-run`, so
 * PLAYWRIGHT_BROWSERS_PATH and any Playwright-managed cache location are honored
 * instead of being hard-coded here.
 *
 * Usage:
 *   node scripts/playwright-browsers.mjs ensure
 *   node scripts/playwright-browsers.mjs verify
 *   node scripts/playwright-browsers.mjs verify --browsers=chromium,firefox,webkit
 *
 * The CI release gate always uses the default four browsers
 * (chromium, firefox, webkit, msedge); `--browsers` exists only for narrower local runs
 * and must not be used to weaken the gate itself.
 */
import { spawnSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import process from 'node:process'
import { pathToFileURL } from 'node:url'

/** Browsers the release gate is required to exercise. */
export const RELEASE_GATE_BROWSERS = ['chromium', 'firefox', 'webkit', 'msedge']

/** Browsers Playwright downloads into the shared browser cache. */
const REGISTRY_BROWSERS = ['chromium', 'firefox', 'webkit']

const DRY_RUN_HEADER = /^.*\(playwright\s+([a-z0-9-]+)\s+v[^)]*\)\s*$/
const INSTALL_LOCATION = /^\s*Install location:\s+(.+?)\s*$/

/**
 * Parse `playwright install --dry-run` output into browser -> install locations.
 * FFmpeg entries and the system Edge channel (`<system>`) are ignored because they
 * are not cached browser directories.
 */
export function parseDryRunLocations(stdout) {
  const locations = new Map()
  let browser = null
  for (const line of String(stdout).split(/\r?\n/)) {
    const header = line.match(DRY_RUN_HEADER)
    if (header) {
      browser = header[1]
      continue
    }
    const location = line.match(INSTALL_LOCATION)
    if (!location || !browser) continue
    const value = location[1]
    if (browser !== 'ffmpeg' && value !== '<system>') {
      const resolved = path.resolve(value)
      const existing = locations.get(browser) ?? []
      existing.push(resolved)
      locations.set(browser, existing)
    }
    browser = null
  }
  return locations
}

/** Map a Playwright install name to the browser that installs it. */
function owningBrowser(installName, browsers) {
  if (installName === 'chromium-headless-shell') {
    return browsers.includes('chromium') ? 'chromium' : null
  }
  return browsers.includes(installName) ? installName : null
}

/**
 * Return the install locations that are missing for the requested registry browsers.
 * A `chromium` requirement also covers the headless shell that Playwright installs
 * alongside it.
 */
export function missingRegistryInstalls(locations, browsers = REGISTRY_BROWSERS) {
  const missing = []
  for (const [installName, installLocations] of locations) {
    if (!owningBrowser(installName, browsers)) continue
    for (const location of installLocations) {
      if (!fs.existsSync(location)) missing.push({ browser: installName, location })
    }
  }
  return missing
}

/** Platform-specific location of the system Microsoft Edge binary used by the `msedge` channel. */
export function edgeExecutablePath(platform = process.platform, env = process.env) {
  if (platform === 'linux') return '/opt/microsoft/msedge/msedge'
  if (platform === 'darwin') {
    return '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge'
  }
  if (platform === 'win32') {
    const programFiles = env['PROGRAMFILES(X86)'] ?? env.ProgramFiles ?? 'C:\\Program Files (x86)'
    return path.join(programFiles, 'Microsoft', 'Edge', 'Application', 'msedge.exe')
  }
  return null
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { stdio: 'inherit', ...options })
  if (result.error) throw result.error
  return result
}

function capture(command, args) {
  const result = spawnSync(command, args, { encoding: 'utf8' })
  if (result.error) throw result.error
  return result
}

function resolveLocations(browsers) {
  const result = capture('npx', [
    '--no-install',
    'playwright',
    'install',
    '--dry-run',
    ...browsers,
  ])
  if (result.status !== 0) {
    throw new Error(
      `Could not resolve Playwright browser locations (exit ${result.status}).\n` +
        `${result.stderr || result.stdout || ''}`.trim(),
    )
  }
  return parseDryRunLocations(result.stdout)
}

function installBrowsers(browsers, { withDeps = false, label = 'Playwright browsers' } = {}) {
  console.log(`[preflight] installing ${label}: ${browsers.join(', ')}${withDeps ? ' (with OS dependencies)' : ''}`)
  const args = ['--no-install', 'playwright', 'install']
  if (withDeps) args.push('--with-deps')
  args.push(...browsers)
  const result = run('npx', args)
  if (result.status !== 0) {
    throw new Error(`Playwright install failed (exit ${result.status}) for ${browsers.join(', ')}`)
  }
}

/** Launch each browser once and close it, proving binaries and OS dependencies work. */
export async function verifyBrowsers({ browsers = RELEASE_GATE_BROWSERS, log = console.log } = {}) {
  const playwright = await import('@playwright/test')
  const launchers = {
    chromium: () => playwright.chromium.launch({ timeout: 60_000 }),
    firefox: () => playwright.firefox.launch({ timeout: 60_000 }),
    webkit: () => playwright.webkit.launch({ timeout: 60_000 }),
    msedge: () => playwright.chromium.launch({ channel: 'msedge', timeout: 60_000 }),
  }

  for (const name of browsers) {
    const launch = launchers[name]
    if (!launch) throw new Error(`Unknown Playwright browser '${name}'`)
    let browser
    try {
      browser = await launch()
      log(`PLAYWRIGHT_BROWSER_OK ${name}`)
    } catch (error) {
      throw new Error(
        `Playwright could not launch ${name}. The browser binary or an OS dependency is missing.\n` +
          `Run 'npm run e2e:browsers' to install it, then retry.\n${error.message}`,
      )
    } finally {
      if (browser) await browser.close()
    }
  }
  log(`PLAYWRIGHT_PREFLIGHT_OK browsers=${browsers.join(',')}`)
}

/** Install anything missing, then verify the full requested browser set. */
export async function ensureBrowsers({
  browsers = RELEASE_GATE_BROWSERS,
  platform = process.platform,
  log = console.log,
} = {}) {
  const registryBrowsers = browsers.filter((browser) => REGISTRY_BROWSERS.includes(browser))
  const linux = platform === 'linux'

  const locations = resolveLocations(registryBrowsers)
  const missing = missingRegistryInstalls(locations, registryBrowsers)
  const resolved = new Set(
    [...locations.keys()].map((name) => owningBrowser(name, registryBrowsers)).filter(Boolean),
  )
  for (const browser of registryBrowsers) {
    if (!resolved.has(browser)) missing.push({ browser, location: '<unresolved>' })
  }

  if (missing.length > 0) {
    log(
      `[preflight] missing browser installs: ` +
        `${[...new Set(missing.map((entry) => entry.browser))].join(', ')}`,
    )
    installBrowsers(registryBrowsers, { withDeps: linux })
  } else if (linux) {
    // A cache hit restores the browser binaries but not the OS packages a fresh
    // runner image may lack, so always reconcile the system dependencies.
    log('[preflight] browser cache hit; reconciling OS dependencies')
    const deps = capture('npx', ['--no-install', 'playwright', 'install-deps', ...registryBrowsers])
    if (deps.status !== 0) {
      log(
        '[preflight] install-deps did not complete; falling through to launch verification ' +
          '(a missing library will still fail the gate here).',
      )
      if (deps.stderr) log(deps.stderr.trim())
    }
  }

  if (browsers.includes('msedge')) {
    const edge = edgeExecutablePath(platform)
    if (!edge || !fs.existsSync(edge)) {
      installBrowsers(['msedge'], { withDeps: linux })
    } else {
      log(`[preflight] Microsoft Edge present at ${edge}`)
    }
  }

  return verifyBrowsers({ browsers, log })
}

function parseBrowsers(args) {
  const flag = args.find((arg) => arg.startsWith('--browsers='))
  const fromEnv = process.env.PLAYWRIGHT_REQUIRED_BROWSERS
  const value = flag ? flag.slice('--browsers='.length) : fromEnv
  if (!value) return RELEASE_GATE_BROWSERS
  const browsers = value.split(',').map((browser) => browser.trim()).filter(Boolean)
  const unknown = browsers.filter((browser) => !RELEASE_GATE_BROWSERS.includes(browser))
  if (unknown.length > 0) {
    throw new Error(`Unknown browser(s): ${unknown.join(', ')}. Supported: ${RELEASE_GATE_BROWSERS.join(', ')}`)
  }
  return browsers
}

async function main() {
  const [command = 'ensure', ...args] = process.argv.slice(2)
  const browsers = parseBrowsers(args)
  if (command === 'ensure') {
    await ensureBrowsers({ browsers })
    return
  }
  if (command === 'verify') {
    await verifyBrowsers({ browsers })
    return
  }
  throw new Error(`Unknown command '${command}'. Use 'ensure' or 'verify'.`)
}

const invokedDirectly =
  process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href

if (invokedDirectly) {
  main().catch((error) => {
    console.error(`[preflight] ${error.message}`)
    process.exit(1)
  })
}
