/* eslint-disable security/detect-non-literal-fs-filename -- this gate intentionally scans repository files */
import { describe, expect, it } from 'vitest'
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

/**
 * Deterministic legacy-styling removal gate (T023).
 *
 * Fails when any of the following reappears in production source:
 *  - a `bootstrap` dependency;
 *  - an `App.css` / legacy root `index.css` import;
 *  - a `@import` of Bootstrap from the stylesheet layer;
 *  - a Bootstrap fingerprint in the emitted production CSS.
 */
const thisFile = fileURLToPath(import.meta.url)
const stylesDir = dirname(thisFile)
const webRoot = resolve(stylesDir, '../..')
const srcRoot = resolve(webRoot, 'src')
const packageJson = JSON.parse(readFileSync(resolve(webRoot, 'package.json'), 'utf8')) as {
  dependencies?: Record<string, string>
  devDependencies?: Record<string, string>
}

function walk(dir: string): string[] {
  return readdirSync(dir).flatMap((entry) => {
    const full = join(dir, entry)
    return statSync(full).isDirectory() ? walk(full) : [full]
  })
}

const sourceFiles = walk(srcRoot).filter(
  (file) => /\.(ts|tsx|css)$/.test(file) && !/\.test\.(ts|tsx)$/.test(file),
)

describe('legacy styling removal gate', () => {
  it('does not declare bootstrap as a dependency', () => {
    const declared = {
      ...(packageJson.dependencies ?? {}),
      ...(packageJson.devDependencies ?? {}),
    }
    expect(Object.keys(declared)).not.toContain('bootstrap')
  })

  it('does not import App.css or a legacy root index.css', () => {
    const offenders = sourceFiles.filter((file) => {
      const text = readFileSync(file, 'utf8')
      return (
        /import\s+['"][^'"]*App\.css['"]/.test(text) ||
        /import\s+['"](?:\.\/|\.\.\/)*index\.css['"]/.test(text)
      )
    })
    expect(offenders).toEqual([])
  })

  it('does not @import Bootstrap from the stylesheet layer', () => {
    const offenders = sourceFiles.filter((file) => /@import[^;]*bootstrap/i.test(readFileSync(file, 'utf8')))
    expect(offenders).toEqual([])
  })

  it('emits no Bootstrap fingerprint when a production build is present', () => {
    const assetsDir = resolve(webRoot, 'dist/assets')
    if (!existsSync(assetsDir)) {
      // A clean checkout has no build output; the source checks above still run.
      expect(true).toBe(true)
      return
    }
    const cssFiles = readdirSync(assetsDir).filter((file) => file.endsWith('.css'))
    const fingerprints = cssFiles.filter((file) => {
      const text = readFileSync(join(assetsDir, file), 'utf8')
      return /Bootstrap\s+v4|\.navbar-expand|\.col-md-\d/.test(text)
    })
    expect(fingerprints).toEqual([])
  })
})
