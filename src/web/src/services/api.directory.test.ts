import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import type { AccountDirectoryResponse, DirectoryChurch, MemberDirectoryResponse } from './api'

/**
 * T094 / INC2 — the web directory types keep the same minimal `{id,name,address}` church shape as
 * the backend projection. The backend mapper test owns the serialization assertions; this test
 * guards the client contract against a selector DTO (e.g. `parentChurchName`) leaking in.
 */
describe('directory response types', () => {
  const source = readFileSync(resolve(process.cwd(), 'src/services/api.ts'), 'utf8')

  function interfaceBody(name: string): string {
    const marker = `export interface ${name} {`
    const start = source.indexOf(marker)
    expect(start, `interface ${name} must exist`).toBeGreaterThan(-1)
    const end = source.indexOf('\n}', start)
    expect(end, `interface ${name} must close`).toBeGreaterThan(start)
    return source.slice(start + marker.length, end)
  }

  it('DirectoryChurch declares exactly id, name, and address', () => {
    const fields = interfaceBody('DirectoryChurch')
      .split('\n')
      .map((line) => line.trim())
      .filter((line) => line.includes(':'))
      .map((line) => line.slice(0, line.indexOf(':')).replace('?', '').trim())
    expect(fields).toEqual(['id', 'name', 'address'])
  })

  it('both directory responses use DirectoryChurch and never selector-only fields', () => {
    const member = interfaceBody('MemberDirectoryResponse')
    const account = interfaceBody('AccountDirectoryResponse')

    expect(member).toContain('church?: DirectoryChurch')
    expect(account).toContain('church?: DirectoryChurch')
    for (const body of [member, account]) {
      expect(body).not.toContain('parentChurchName')
      expect(body).not.toContain('parentChurch')
    }
    expect(member).not.toContain('userId')
    expect(member).not.toContain('isAdmin')
    expect(member).not.toContain('baptismRecord')
    expect(account).not.toContain('isAdmin')
    expect(account).not.toContain('baptismRecord')
  })

  it('type-checked fixtures document the minimal church shape', () => {
    const church: DirectoryChurch = { id: 1, name: 'A', address: '1 A Way' }
    const member: Pick<MemberDirectoryResponse, 'church' | 'readOnly'> = { church, readOnly: true }
    const account: Pick<AccountDirectoryResponse, 'church'> = { church }

    expect(member.church).toEqual({ id: 1, name: 'A', address: '1 A Way' })
    expect(account.church).toEqual({ id: 1, name: 'A', address: '1 A Way' })
  })
})
