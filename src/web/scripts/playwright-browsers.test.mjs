import test from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'

import {
  RELEASE_GATE_BROWSERS,
  edgeExecutablePath,
  missingRegistryInstalls,
  parseDryRunLocations,
} from './playwright-browsers.mjs'

const DRY_RUN = `
Chrome for Testing 148.0.7778.96 (playwright chromium v1223)
  Install location:    /tmp/pw-cache/chromium-1223
  Download url:        https://example.test/chromium.zip

FFmpeg (playwright ffmpeg v1011)
  Install location:    /tmp/pw-cache/ffmpeg-1011
  Download url:        https://example.test/ffmpeg.zip

Chrome Headless Shell 148.0.7778.96 (playwright chromium-headless-shell v1223)
  Install location:    /tmp/pw-cache/chromium_headless_shell-1223

Firefox 150.0.2 (playwright firefox v1522)
  Install location:    /tmp/pw-cache/firefox-1522

WebKit 26.4 (playwright webkit v2287)
  Install location:    /tmp/pw-cache/webkit-2287

Msedge (playwright msedge vundefined)
  Install location:    <system>
`

test('release gate requires chromium, firefox, webkit and msedge', () => {
  assert.deepEqual(RELEASE_GATE_BROWSERS, ['chromium', 'firefox', 'webkit', 'msedge'])
})

test('parses browser install locations and ignores ffmpeg and the system Edge channel', () => {
  const locations = parseDryRunLocations(DRY_RUN)
  assert.deepEqual([...locations.keys()].sort(), [
    'chromium',
    'chromium-headless-shell',
    'firefox',
    'webkit',
  ])
  assert.deepEqual(locations.get('chromium'), [path.resolve('/tmp/pw-cache/chromium-1223')])
  assert.deepEqual(locations.get('firefox'), [path.resolve('/tmp/pw-cache/firefox-1522')])
  assert.deepEqual(locations.get('webkit'), [path.resolve('/tmp/pw-cache/webkit-2287')])
})

test('reports only missing installs and treats the chromium headless shell as chromium', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'pw-preflight-'))
  try {
    const chromium = path.join(root, 'chromium')
    fs.mkdirSync(chromium)
    const locations = new Map([
      ['chromium', [chromium]],
      ['chromium-headless-shell', [path.join(root, 'chromium-headless-shell')]],
      ['firefox', [path.join(root, 'firefox')]],
      ['webkit', [path.join(root, 'webkit')]],
    ])

    const missing = missingRegistryInstalls(locations)
    assert.deepEqual(missing.map((entry) => entry.browser).sort(), [
      'chromium-headless-shell',
      'firefox',
      'webkit',
    ])

    const firefoxOnly = missingRegistryInstalls(locations, ['firefox'])
    assert.deepEqual(firefoxOnly.map((entry) => entry.browser), ['firefox'])
  } finally {
    fs.rmSync(root, { recursive: true, force: true })
  }
})

test('resolves the Edge channel executable per platform', () => {
  assert.equal(edgeExecutablePath('linux'), '/opt/microsoft/msedge/msedge')
  assert.equal(
    edgeExecutablePath('darwin'),
    '/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge',
  )
  assert.equal(
    edgeExecutablePath('win32', { 'PROGRAMFILES(X86)': 'C:\\Program Files (x86)' }),
    path.join('C:\\Program Files (x86)', 'Microsoft', 'Edge', 'Application', 'msedge.exe'),
  )
})
