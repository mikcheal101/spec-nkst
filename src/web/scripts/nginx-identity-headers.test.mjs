// Guards the edge identity contract in nginx.conf:
//  - client-supplied X-Ssl-Client-Verified / X-Ssl-Client-CN never reach an upstream,
//  - every proxy_pass route inherits the shared header set (or repeats it),
//  - no upstream is declared without a consumer (nginx resolves upstream hostnames
//    at startup, so a dead upstream breaks boot for deployments without that service).
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { test } from 'node:test'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const conf = readFileSync(join(root, 'nginx.conf'), 'utf8')

/** Every `location ... { ... }` block, with balanced braces. */
function locationBlocks(source) {
  const blocks = []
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
    blocks.push({
      start,
      header: source.slice(start, open).trim(),
      body: source.slice(open + 1, end),
    })
    re.lastIndex = end
  }
  return blocks
}

const blocks = locationBlocks(conf)
const serverText = conf.slice(0, blocks[0]?.start ?? conf.length)
const proxied = blocks.filter((block) => /(^|\s)proxy_pass\s/.test(block.body))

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

test('server level strips client identity headers', () => {
  assert.match(serverText, STRIP_VERIFIED)
  assert.match(serverText, STRIP_CN)
})

test('every proxy_pass location inherits or repeats the identity strips', () => {
  assert.ok(proxied.length > 0, 'expected proxied locations')
  for (const block of proxied) {
    const definesHeaders = /proxy_set_header\s/.test(block.body)
    if (!definesHeaders) continue // inherits the whole server-level set
    for (const header of SHARED_HEADERS) {
      assert.match(
        block.body,
        header,
        `${block.header} defines proxy_set_header, so it must repeat the full shared set (nginx inherits nothing then)`,
      )
    }
  }
})

test('no location overrides the shared headers without the strips', () => {
  for (const block of blocks) {
    if (!/proxy_set_header\s/.test(block.body)) continue
    assert.match(block.body, STRIP_VERIFIED, block.header)
    assert.match(block.body, STRIP_CN, block.header)
  }
})

test('every upstream is consumed and every proxy_pass upstream is declared', () => {
  const declared = new Set([...conf.matchAll(/upstream\s+([A-Za-z0-9_]+)\s*\{/g)].map((m) => m[1]))
  const consumed = new Set([...conf.matchAll(/proxy_pass\s+https?:\/\/([A-Za-z0-9_]+)/g)].map((m) => m[1]))
  for (const name of declared) {
    assert.ok(consumed.has(name), `upstream ${name} has no proxy_pass consumer`)
  }
  for (const name of consumed) {
    assert.ok(declared.has(name), `proxy_pass references undeclared upstream ${name}`)
  }
})
