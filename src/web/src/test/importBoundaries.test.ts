import { readdirSync, readFileSync } from 'node:fs'
import { dirname, join, resolve, sep } from 'node:path'
import { describe, expect, it } from 'vitest'

// 028-platform-stabilization T105: executable import-boundary guard for the
// members | audit | contributions feature split. Mirrors the one-way flow in
// eslint.config.js (views -> hooks -> api/logic, entry index.ts only, no
// feature -> pages imports) by scanning import statements via file reads.
// Nothing here runtime-imports application code, so a boundary break cannot
// hide behind module side effects or mock hoisting.
const TEST_DIR = decodeURIComponent(new URL('.', import.meta.url).pathname)
const FEATURES = ['members', 'audit', 'contributions']
const LAYERS = ['components', 'hooks', 'api', 'validation', 'logic']

interface ParsedImport {
  spec: string
  typeOnly: boolean
}

interface Violation {
  file: string
  spec: string
  rule: string
}

function findSrcRoot(): string {
  let dir = process.cwd()
  for (;;) {
    try {
    // eslint-disable-next-line security/detect-non-literal-fs-filename -- test scans deterministic repo paths only.
      readdirSync(resolve(dir, 'src', 'features'))
      return resolve(dir, 'src')
    } catch {
      // Not this directory: keep climbing toward the workspace root.
      const parent = dirname(dir)
      if (parent === dir) return resolve(TEST_DIR, '..')
      dir = parent
    }
  }
}

const SRC_ROOT = findSrcRoot()

function stripComments(source: string): string {
  const withoutBlock = source.replace(/\/\*[\s\S]*?\*\//g, '')
  return withoutBlock
    .split('\n')
    .map((line) => line.split('//')[0])
    .join('\n')
}

function parseImports(source: string): ParsedImport[] {
  const clean = stripComments(source)
  const found: ParsedImport[] = []
    // eslint-disable-next-line security/detect-unsafe-regex -- static bounded patterns over import specifiers.
  const fromRe = /(import|export)\s+(type\s+)?[^;'"]*?from\s*['"]([^'"]+)['"]/g
  let match: RegExpExecArray | null
  while ((match = fromRe.exec(clean)) !== null) {
    found.push({ spec: match[3], typeOnly: match[2] !== undefined })
  }
  const sideRe = /import\s*['"]([^'"]+)['"]/g
  while ((match = sideRe.exec(clean)) !== null) {
    found.push({ spec: match[1], typeOnly: false })
  }
  return found
}

function resolveSpec(fromFile: string, spec: string): string | null {
  if (!spec.startsWith('.')) return null
  return resolve(dirname(fromFile), spec)
}

function featureOf(absPath: string, srcRoot: string): string | null {
  const prefix = srcRoot + sep
  const rel = absPath.startsWith(prefix) ? absPath.slice(prefix.length) : absPath
  const parts = rel.split(sep)
  if (parts[0] === 'features' && parts.length > 1 && parts[1] !== '') return parts[1]
  return null
}

function layerOf(absPath: string, srcRoot: string): string {
  const prefix = srcRoot + sep
  const rel = absPath.startsWith(prefix) ? absPath.slice(prefix.length) : absPath
  const parts = rel.split(sep)
  if (parts[0] === 'features' && parts.length > 2 && LAYERS.includes(parts[2])) return parts[2]
  return 'other'
}

function isEntryTail(spec: string): boolean {
    // eslint-disable-next-line security/detect-unsafe-regex -- static bounded patterns over import specifiers.
  const match = spec.match(/features\/[A-Za-z0-9_-]+(\/[^'"]*)?$/)
  if (match === null) return true
  const tail = match[1] ?? ''
  return tail === '' || tail === '/index' || tail.startsWith('/index.')
}

function checkComposition(spec: string, resolved: string | null, srcRoot: string): string | null {
  if (!isEntryTail(spec)) return 'entry-point'
  if (resolved === null) return null
  const feature = featureOf(resolved, srcRoot)
  if (feature === null) return null
  const base = resolve(srcRoot, 'features', feature)
  const rel = resolved === base ? '' : resolved.slice(base.length + 1)
  // eslint-disable-next-line security/detect-unsafe-regex -- static bounded pattern over an index filename.
  if (rel !== '' && !/^index(\.tsx?)?$/.test(rel)) return 'entry-point'
  return null
}

function isCompositionTarget(resolved: string, srcRoot: string): boolean {
  const pagesDir = resolve(srcRoot, 'pages')
  if (resolved === pagesDir || resolved.startsWith(pagesDir + sep)) return true
  const base = resolved.split(sep).pop() ?? ''
  return base === 'App.tsx' || base === 'main.tsx'
}

function checkLayer(fromFile: string, resolved: string | null, typeOnly: boolean, srcRoot: string): string | null {
  if (resolved === null) return null
  const fromLayer = layerOf(fromFile, srcRoot)
  const toLayer = layerOf(resolved, srcRoot)
  if (fromLayer === 'other' || toLayer === 'other' || fromLayer === toLayer) return null
  if (fromLayer === 'components') {
    if ((toLayer === 'api' || toLayer === 'validation') && !typeOnly) return 'layer'
    return null
  }
  if (fromLayer === 'hooks') return toLayer === 'components' ? 'layer' : null
  if (fromLayer === 'logic' && (typeOnly || (toLayer !== 'components' && toLayer !== 'hooks'))) return null
  if (fromLayer === 'logic') return 'layer'
  if (toLayer === 'logic') return null
  return typeOnly ? null : 'layer'
}

function bareFeatureName(spec: string): string | null {
  const match = spec.match(/features\/([A-Za-z0-9_-]+)/)
  return match === null ? null : match[1]
}

function checkFeature(fromFile: string, owner: string, spec: string, resolved: string | null, typeOnly: boolean, srcRoot: string): string | null {
  const target = resolved === null ? bareFeatureName(spec) : featureOf(resolved, srcRoot)
  if (target !== null && target !== owner) return 'cross-feature'
  if (resolved !== null && isCompositionTarget(resolved, srcRoot)) return 'feature-composition'
  if (/(^|\/)pages(\/|$)/.test(spec)) return 'feature-composition'
  return checkLayer(fromFile, resolved, typeOnly, srcRoot)
}

function checkImport(fromFile: string, spec: string, typeOnly: boolean, srcRoot: string): string | null {
  const owner = featureOf(fromFile, srcRoot)
  if (owner === null) return checkComposition(spec, resolveSpec(fromFile, spec), srcRoot)
  return checkFeature(fromFile, owner, spec, resolveSpec(fromFile, spec), typeOnly, srcRoot)
}

function collectFiles(dir: string, out: string[] = []): string[] {
  // eslint-disable-next-line security/detect-non-literal-fs-filename -- test scans deterministic repo paths only.
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === 'node_modules' || entry.name === '__tests__') continue
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      collectFiles(full, out)
    } else if (/\.(ts|tsx)$/.test(entry.name)) {
      if (!entry.name.includes('.test.') && !entry.name.endsWith('.d.ts')) out.push(full)
    }
  }
  return out
}

function scanFiles(files: string[], srcRoot: string): Violation[] {
  const violations: Violation[] = []
  for (const file of files) {
    // eslint-disable-next-line security/detect-non-literal-fs-filename -- test scans deterministic repo paths only.
    const source = readFileSync(file, 'utf8')
    for (const item of parseImports(source)) {
      const rule = checkImport(file, item.spec, item.typeOnly, srcRoot)
      if (rule !== null) violations.push({ file, spec: item.spec, rule })
    }
  }
  return violations
}

function featureFiles(): string[] {
  const out: string[] = []
  for (const name of FEATURES) collectFiles(resolve(SRC_ROOT, 'features', name), out)
  return out
}

function compositionFiles(): string[] {
  const featuresDir = resolve(SRC_ROOT, 'features') + sep
  const testDir = resolve(SRC_ROOT, 'test') + sep
  return collectFiles(SRC_ROOT).filter((f) => !f.startsWith(featuresDir) && !f.startsWith(testDir))
}

function describeViolation(v: Violation): string {
  return `${v.file.replace(SRC_ROOT + sep, '')} -> ${v.spec} [${v.rule}]`
}

describe('import boundary checker (synthetic red-proof)', () => {
  const root = `${sep}repo${sep}src`
  const comp = (spec: string, typeOnly = false): string | null => {
    return checkImport(`${root}${sep}pages${sep}View.tsx`, spec, typeOnly, root)
  }
  const feat = (feature: string, layer: string, spec: string, typeOnly = false): string | null => {
    const file = `${root}${sep}features${sep}${feature}${sep}${layer}${sep}File.ts`
    return checkImport(file, spec, typeOnly, root)
  }

  it('flags composition imports of feature internals', () => {
    expect(comp('../features/members/components/MembersPage')).toBe('entry-point')
  })

  it('allows composition imports through the feature entry point', () => {
    expect(comp('../features/members')).toBeNull()
    expect(comp('../features/audit/index')).toBeNull()
  })

  it('flags one-way layer violations inside a feature', () => {
    expect(feat('members', 'components', '../api/memberLookup')).toBe('layer')
    expect(feat('members', 'hooks', '../components/MembersTable')).toBe('layer')
    expect(feat('members', 'api', '../hooks/useMembersDirectory')).toBe('layer')
    expect(feat('members', 'logic', '../components/MembersTable')).toBe('layer')
  })

  it('allows views to consume hooks and type-only leaf contracts', () => {
    expect(feat('members', 'components', '../hooks/useMembersDirectory')).toBeNull()
    expect(feat('members', 'components', '../api/memberLookup', true)).toBeNull()
    expect(feat('contributions', 'logic', '../hooks/useContributions', true)).toBeNull()
  })

  it('flags cross-feature and feature-to-composition escapes', () => {
    expect(feat('members', 'hooks', '../../audit/api/auditLedgerApi')).toBe('cross-feature')
    expect(feat('members', 'hooks', '../../../pages/Members')).toBe('feature-composition')
  })
})

describe('feature import boundaries (028-platform-stabilization T105)', () => {
  it('exposes an entry point per feature', () => {
    expect(featureFiles().length).toBeGreaterThan(0)
    for (const name of FEATURES) {
      const entries = collectFiles(resolve(SRC_ROOT, 'features', name))
      expect(entries.some((f) => /index\.tsx?$/.test(f))).toBe(true)
    }
  })

  it('keeps composition imports on feature entry points', () => {
    expect(compositionFiles().length).toBeGreaterThan(0)
    const bad = scanFiles(compositionFiles(), SRC_ROOT)
    expect(bad.map(describeViolation)).toEqual([])
  })

  it('keeps features isolated from each other and from composition', () => {
    const bad = scanFiles(featureFiles(), SRC_ROOT).filter((v) => v.rule !== 'layer')
    expect(bad.map(describeViolation)).toEqual([])
  })

  it('keeps the one-way layer flow components to hooks to api and logic', () => {
    const bad = scanFiles(featureFiles(), SRC_ROOT).filter((v) => v.rule === 'layer')
    expect(bad.map(describeViolation)).toEqual([])
  })
})
