import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { describe, expect, it } from 'vitest'
import {
  fixtureEnvValues,
  generatePassword,
  generateUsername,
  loadEnvFile,
  parseEnvFile,
  resolveEndpoints,
  resolveEnvValue,
  seedAdminPasswordCandidates,
  withEnvValues,
  withGeneratedCredentials,
} from '../../scripts/prepare-e2e-auth.mjs'

describe('prepare-e2e-auth helpers', () => {
  it('replaces only generated credential keys and preserves other env settings', () => {
    const original = [
      '# local E2E settings',
      'PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000',
      'E2E_AUTH_API_URL=http://127.0.0.1:81',
      'PROFILE_E2E_USERNAME="old-user"',
      'PROFILE_E2E_PASSWORD=old-secret',
    ].join('\n')

    const result = withGeneratedCredentials(original, 'new-user', 'p@ss-word_123')
    const parsed = parseEnvFile(result)

    expect(parsed.get('PLAYWRIGHT_BASE_URL')).toBe('http://127.0.0.1:3000')
    expect(parsed.get('E2E_AUTH_API_URL')).toBe('http://127.0.0.1:81')
    expect(parsed.get('PROFILE_E2E_USERNAME')).toBe('new-user')
    expect(parsed.get('PROFILE_E2E_PASSWORD')).toBe('p@ss-word_123')
    expect(result).not.toContain('old-user')
    expect(result).not.toContain('old-secret')
  })

  it('generates a numeric member identifier and a policy-compliant password', () => {
    expect(generateUsername()).toMatch(/^0\d{11}$/)
    const password = generatePassword()
    expect(password).toMatch(/^[A-Za-z0-9!_-]{32}$/)
    expect(password).toMatch(/[A-Z]/)
    expect(password).toMatch(/[a-z]/)
    expect(password).toMatch(/\d/)
    expect(password).toMatch(/[^A-Za-z0-9]/)
    expect(password).not.toBe(generatePassword())
  })

  it('parses comments, CRLF, export prefixes and quoted values consistently', () => {
    const parsed = parseEnvFile([
      '# comment',
      '',
      'PLAYWRIGHT_BASE_URL="http://127.0.0.1:3000"',
      "export E2E_AUTH_API_URL='http://127.0.0.1:81'",
      'E2E_API_URL=http://127.0.0.1:82',
    ].join('\r\n'))

    expect(parsed.get('PLAYWRIGHT_BASE_URL')).toBe('http://127.0.0.1:3000')
    expect(parsed.get('E2E_AUTH_API_URL')).toBe('http://127.0.0.1:81')
    expect(parsed.get('E2E_API_URL')).toBe('http://127.0.0.1:82')
    expect(parsed.size).toBe(3)
  })

  it('loads and parses an env file from disk', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nkst-e2e-env-'))
    const envPath = path.join(dir, '.env.e2e')
    try {
      // eslint-disable-next-line security/detect-non-literal-fs-filename -- temp path built from mkdtempSync
      fs.writeFileSync(envPath, '# local\nexport E2E_API_URL="http://file:82"\n', 'utf8')
      const parsed = loadEnvFile(envPath)
      expect(parsed.get('E2E_API_URL')).toBe('http://file:82')
    } finally {
      fs.rmSync(dir, { recursive: true, force: true })
    }
  })

  it('resolves values as process.env > .env.e2e > default, treating blanks as absent', () => {
    const fileEnv = new Map([['E2E_AUTH_API_URL', 'http://file:81']])

    expect(resolveEnvValue('E2E_AUTH_API_URL', 'http://default:81', { E2E_AUTH_API_URL: 'http://shell:81' }, fileEnv)).toBe('http://shell:81')
    expect(resolveEnvValue('E2E_AUTH_API_URL', 'http://default:81', {}, fileEnv)).toBe('http://file:81')
    expect(resolveEnvValue('E2E_AUTH_API_URL', 'http://default:81', { E2E_AUTH_API_URL: '   ' }, fileEnv)).toBe('http://file:81')
    expect(resolveEnvValue('E2E_AUTH_API_URL', 'http://default:81', {}, new Map())).toBe('http://default:81')
  })

  it('resolves both API endpoints with the same precedence', () => {
    const endpoints = resolveEndpoints(
      new Map([['E2E_API_URL', 'http://file:82']]),
      { E2E_AUTH_API_URL: 'http://shell:81' },
    )

    expect(endpoints).toEqual({ authApiUrl: 'http://shell:81', apiUrl: 'http://file:82' })
  })

  it('replaces every supplied env key while preserving comments and unrelated settings', () => {
    const original = [
      '# fixture settings',
      'PLAYWRIGHT_BASE_URL=http://127.0.0.1:3000',
      'export E2E_ASSIGNEE_A_USER_ID="old-a"',
      'E2E_PARENT_CHURCH_ID=1',
    ].join('\n')

    const result = withEnvValues(original, {
      E2E_ASSIGNEE_A_USER_ID: '42',
      E2E_PARENT_CHURCH_ID: '9',
    })
    const parsed = parseEnvFile(result)

    expect(result).toContain('# fixture settings')
    expect(parsed.get('PLAYWRIGHT_BASE_URL')).toBe('http://127.0.0.1:3000')
    expect(parsed.get('E2E_ASSIGNEE_A_USER_ID')).toBe('42')
    expect(parsed.get('E2E_PARENT_CHURCH_ID')).toBe('9')
    expect(result).not.toContain('old-a')
  })

  it('preserves deterministic fixture keys when rotating generated credentials', () => {
    const original = [
      'PROFILE_E2E_USERNAME=old-user',
      'PROFILE_E2E_PASSWORD=old-secret',
      'E2E_ASSIGNEE_A_USER_ID=42',
      'E2E_ASSIGNEE_B_DISPLAY_NAME="E2E Assignee B"',
    ].join('\n')

    const result = withGeneratedCredentials(original, 'new-user', 'new-secret')
    const parsed = parseEnvFile(result)

    expect(parsed.get('PROFILE_E2E_USERNAME')).toBe('new-user')
    expect(parsed.get('PROFILE_E2E_PASSWORD')).toBe('new-secret')
    expect(parsed.get('E2E_ASSIGNEE_A_USER_ID')).toBe('42')
    expect(parsed.get('E2E_ASSIGNEE_B_DISPLAY_NAME')).toBe('E2E Assignee B')
  })

  it('serializes all deterministic fixture keys needed by the hierarchy spec', () => {
    const values = fixtureEnvValues({
      adminUsername: '090000000001',
      adminPassword: 'generated-secret',
      adminUserId: 7,
      rootChurchId: 1,
      parentChurchId: 2,
      parentChurchName: 'E2E-PARENT-CHURCH',
      assignees: {
        A: { userId: 8, memberId: 18, username: '090000000002', displayName: 'E2E Assignee A' },
        B: { userId: 9, memberId: 19, username: '090000000003', displayName: 'E2E Assignee B' },
      },
    })

    expect(values).toMatchObject({
      PROFILE_E2E_USERNAME: '090000000001',
      PROFILE_E2E_PASSWORD: 'generated-secret',
      E2E_ADMIN_USER_ID: '7',
      E2E_ROOT_CHURCH_ID: '1',
      E2E_PARENT_CHURCH_ID: '2',
      E2E_PARENT_CHURCH_NAME: 'E2E-PARENT-CHURCH',
      E2E_ASSIGNEE_A_USER_ID: '8',
      E2E_ASSIGNEE_A_MEMBER_ID: '18',
      E2E_ASSIGNEE_A_USERNAME: '090000000002',
      E2E_ASSIGNEE_A_DISPLAY_NAME: 'E2E Assignee A',
      E2E_ASSIGNEE_B_USER_ID: '9',
      E2E_ASSIGNEE_B_MEMBER_ID: '19',
      E2E_ASSIGNEE_B_USERNAME: '090000000003',
      E2E_ASSIGNEE_B_DISPLAY_NAME: 'E2E Assignee B',
    })
  })

  it('orders seeded super-admin password candidates without any fixed default', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nkst-seed-'))
    const seedFile = path.join(dir, 'super-admin-temporary-password.txt')
    try {
      // eslint-disable-next-line security/detect-non-literal-fs-filename -- temp path built from mkdtempSync
      fs.writeFileSync(seedFile, 'from-seed-file\n', 'utf8')

      expect(seedAdminPasswordCandidates({
        env: { SEED_ADMIN_PASSWORD: 'from-env' },
        fileEnv: new Map([['SEED_ADMIN_PASSWORD', 'from-env-file']]),
        seedFilePath: seedFile,
      })).toEqual(['from-env', 'from-env-file', 'from-seed-file'])

      expect(seedAdminPasswordCandidates({
        env: {},
        fileEnv: new Map(),
        seedFilePath: seedFile,
      })).toEqual(['from-seed-file'])

      expect(seedAdminPasswordCandidates({
        env: {},
        fileEnv: new Map(),
        seedFilePath: path.join(dir, 'missing.txt'),
      })).toEqual([])
    } finally {
      fs.rmSync(dir, { recursive: true, force: true })
    }
  })

  it('uses an explicit secret when the seed file is present but unreadable', () => {
    const permissionError = Object.assign(new Error('EACCES: permission denied'), { code: 'EACCES' })
    const unreadableFileSystem = {
      existsSync: () => true,
      readFileSync: () => {
        throw permissionError
      },
    } as unknown as typeof fs

    expect(seedAdminPasswordCandidates({
      env: { SEED_ADMIN_PASSWORD: 'from-env' },
      fileEnv: new Map(),
      seedFilePath: '/seed/super-admin-temporary-password.txt',
      fileSystem: unreadableFileSystem,
    })).toEqual(['from-env'])

    expect(seedAdminPasswordCandidates({
      env: {},
      fileEnv: new Map(),
      seedFilePath: '/seed/super-admin-temporary-password.txt',
      fileSystem: unreadableFileSystem,
    })).toEqual([])
  })

  it('surfaces seed file read failures other than permission denied', () => {
    const ioError = Object.assign(new Error('EIO: i/o error'), { code: 'EIO' })
    const failingFileSystem = {
      existsSync: () => true,
      readFileSync: () => {
        throw ioError
      },
    } as unknown as typeof fs

    expect(() => seedAdminPasswordCandidates({
      env: {},
      fileEnv: new Map(),
      seedFilePath: '/seed/super-admin-temporary-password.txt',
      fileSystem: failingFileSystem,
    })).toThrow(ioError)
  })

  it('deduplicates identical seeded super-admin password candidates', () => {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'nkst-seed-'))
    const seedFile = path.join(dir, 'super-admin-temporary-password.txt')
    try {
      // eslint-disable-next-line security/detect-non-literal-fs-filename -- temp path built from mkdtempSync
      fs.writeFileSync(seedFile, 'same-secret', 'utf8')
      expect(seedAdminPasswordCandidates({
        env: { SEED_ADMIN_PASSWORD: 'same-secret' },
        fileEnv: new Map(),
        seedFilePath: seedFile,
      })).toEqual(['same-secret'])
    } finally {
      fs.rmSync(dir, { recursive: true, force: true })
    }
  })
})
