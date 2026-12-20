// @vitest-environment node
/**
 * Guards the edge identity contract in every nginx config the web tier ships
 * (src/web/nginx.conf and the Helm web ConfigMap):
 *  - client-supplied X-Ssl-Client-Verified / X-Ssl-Client-CN never reach an upstream,
 *  - every proxy_pass route inherits the shared header set (or repeats it),
 *  - no upstream is declared without a consumer (nginx resolves upstream hostnames
 *    at startup, so a dead upstream breaks boot for deployments without that service).
 * Comments are stripped before matching so a commented-out directive can never
 * satisfy a guard.
 */
import { readFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const here = dirname(fileURLToPath(import.meta.url))
const webRoot = resolve(here, '..', '..')
const helmConfigMap = resolve(
  webRoot,
  '..',
  '..',
  'deploy',
  'helm',
  'church-platform',
  'templates',
  'configmap-web-nginx.yaml',
)

/** Drop `#` comments so a commented-out directive cannot satisfy a guard. */
function stripComments(source: string): string {
  return source
    .split('\n')
    .map((line) => {
      const hash = line.indexOf('#')
      return hash === -1 ? line : line.slice(0, hash)
    })
    .join('\n')
}

/** The embedded nginx config of the Helm web ConfigMap (`default.conf: |`). */
function helmNginxConfig(): string {
  const lines = readFileSync(helmConfigMap, 'utf8').split('\n')
  const start = lines.findIndex((line) => /^\s*default\.conf:\s*\|/.test(line))
  if (start < 0) throw new Error('default.conf block missing from the Helm web ConfigMap')
  const keyIndent = lines[start].match(/^\s*/)?.[0].length ?? 0
  const body: string[] = []
  for (const line of lines.slice(start + 1)) {
    const indent = line.match(/^\s*/)?.[0].length ?? 0
    if (line.trim() !== '' && indent <= keyIndent) break
    body.push(line)
  }
  const content = body.filter((line) => line.trim() !== '')
  const blockIndent = Math.min(...content.map((line) => line.match(/^\s*/)?.[0].length ?? 0))
  return body.map((line) => line.slice(blockIndent)).join('\n')
}

/** Every `location ... { ... }` block, with balanced braces. */
function locationBlocks(source: string): Array<{ start: number; header: string; body: string }> {
  const blocks: Array<{ start: number; header: string; body: string }> = []
  const re = /(^|\n)[ \t]*location\b[^{]*\{/g
  let match
  while ((match = re.exec(source)) !== null) {
    const start = match.index + match[1].length
    const open = source.indexOf('{', start)
    let depth = 0
    let end = open
    for (; end < source.length; end += 1) {
      if (source[end] === '{') depth += 1
      else if (source[end] === '}') {
        depth -= 1
        if (depth === 0) break
      }
    }
    blocks.push({ start, header: source.slice(start, open).trim(), body: source.slice(open + 1, end) })
    re.lastIndex = end
  }
  return blocks
}

const STRIP_VERIFIED = /proxy_set_header\s+X-Ssl-Client-Verified\s+""\s*;/
const STRIP_CN = /proxy_set_header\s+X-Ssl-Client-CN\s+""\s*;/
// The complete inherited set; a location that repeats one header must repeat all.
const SHARED_HEADERS = [
  /proxy_set_header\s+Host\s+\$server_name\s*;/,
  /proxy_set_header\s+X-Real-IP\s+\$remote_addr\s*;/,
  /proxy_set_header\s+X-Forwarded-For\s+\$proxy_add_x_forwarded_for\s*;/,
  /proxy_set_header\s+X-Forwarded-Proto\s+\$scheme\s*;/,
  STRIP_VERIFIED,
  STRIP_CN,
]
const HEADER_OVERRIDE = /proxy_set_header\s/
const PROXY_PASS = /(^|\s)proxy_pass\s/

const configs = [
  { name: 'src/web/nginx.conf', source: stripComments(readFileSync(join(webRoot, 'nginx.conf'), 'utf8')) },
  { name: 'Helm web ConfigMap', source: stripComments(helmNginxConfig()) },
]

for (const config of configs) {
  describe(config.name, () => {
    const blocks = locationBlocks(config.source)
    const serverText = config.source.slice(0, blocks[0]?.start ?? config.source.length)
    const proxied = blocks.filter((block) => PROXY_PASS.test(block.body))

    it('server level strips client identity headers', () => {
      expect(serverText).toMatch(STRIP_VERIFIED)
      expect(serverText).toMatch(STRIP_CN)
    })

    it('every proxy_pass location inherits or repeats the identity strips', () => {
      expect(proxied.length).toBeGreaterThan(0)
      for (const block of proxied) {
        if (!HEADER_OVERRIDE.test(block.body)) continue // inherits the whole server-level set
        for (const header of SHARED_HEADERS) {
          expect(
            block.body,
            `${block.header} defines proxy_set_header, so it must repeat the full shared set (nginx inherits nothing then)`,
          ).toMatch(header)
        }
      }
    })

    it('no location overrides the shared headers without the strips', () => {
      for (const block of blocks) {
        if (!HEADER_OVERRIDE.test(block.body)) continue
        expect(block.body, block.header).toMatch(STRIP_VERIFIED)
        expect(block.body, block.header).toMatch(STRIP_CN)
      }
    })

    it('every upstream is consumed and every proxy_pass upstream is declared', () => {
      const declared = new Set(
        [...config.source.matchAll(/upstream\s+([A-Za-z0-9_]+)\s*\{/g)].map((m) => m[1]),
      )
      const consumed = new Set(
        [...config.source.matchAll(/proxy_pass\s+https?:\/\/([A-Za-z0-9_]+)/g)].map((m) => m[1]),
      )
      for (const name of declared) {
        expect(consumed.has(name), `upstream ${name} has no proxy_pass consumer`).toBe(true)
      }
      for (const name of consumed) {
        expect(declared.has(name), `proxy_pass references undeclared upstream ${name}`).toBe(true)
      }
    })
  })
}
