import { describe, expect, it } from 'vitest'
import { hasAnyPermission, hasNormalizedPermission, hasPermission, normalizePermission, normalizePermissions } from './permissions'

describe('permissions utils', () => {
  it('normalizes legacy aliases to RESOURCE:ACTION', () => {
    expect(normalizePermission('CAN_READ_MEMBERS')).toBe('MEMBERS:READ')
    expect(normalizePermission('can_update_church')).toBe('CHURCHES:UPDATE')
    expect(normalizePermission('CAN_MANAGE_USERS')).toBe('USERS:UPDATE')
    expect(normalizePermission('CAN_READ_AUDIT')).toBe('AUDIT:READ')
  })

  it('maps the roles view alias required by the roles list endpoint', () => {
    expect(normalizePermission('CAN_VIEW_ROLES')).toBe('ROLES:VIEW')
    expect(normalizePermission('can_view_roles')).toBe('ROLES:VIEW')
    expect(hasPermission(['can_view_roles'], 'ROLES:VIEW')).toBe(true)
  })

  it('normalizes object and canonical forms', () => {
    expect(normalizePermission({ key: 'ROLES:UPDATE' })).toBe('ROLES:UPDATE')
    expect(normalizePermission({ resource: 'settings', action: 'read' })).toBe('SETTINGS:READ')
    expect(normalizePermission({ legacyAlias: 'CAN_READ_ANNOUNCEMENTS' })).toBe('ANNOUNCEMENTS:READ')
  })

  it('dedupes normalized permissions', () => {
    expect(normalizePermissions(['CAN_READ_MEMBERS', 'MEMBERS:READ', 'members:read'])).toEqual(['MEMBERS:READ'])
  })

  it('checks required permissions using canonical RESOURCE:ACTION', () => {
    const perms = ['CAN_READ_MEMBERS', 'USERS:UPDATE']
    expect(hasPermission(perms, 'MEMBERS:READ')).toBe(true)
    expect(hasPermission(perms, ['MEMBERS:READ', 'USERS:UPDATE'])).toBe(true)
    expect(hasPermission(perms, 'MEMBERS:DELETE')).toBe(false)
  })

  it('checks any permission', () => {
    expect(hasAnyPermission(['ROLES:READ'], ['USERS:READ', 'ROLES:READ'])).toBe(true)
    expect(hasAnyPermission(['ROLES:READ'], ['USERS:READ', 'SETTINGS:READ'])).toBe(false)
  })

  it('handles null, empty and partially specified input', () => {
    expect(normalizePermission(null)).toBeNull()
    expect(normalizePermission(undefined)).toBeNull()
    expect(normalizePermission('')).toBeNull()
    expect(normalizePermission('   ')).toBeNull()
    expect(normalizePermission({ name: 'CAN_CREATE_CHURCH' })).toBe('CHURCHES:CREATE')
    expect(normalizePermission({ resource: 'church', action: 'update', legacyAlias: 'CAN_READ_MEMBERS' })).toBe('CHURCH:UPDATE')
    expect(normalizePermission({ resource: 'church' })).toBeNull()
    expect(normalizePermission({ action: 'read' })).toBeNull()
    expect(normalizePermission({})).toBeNull()
    expect(normalizePermissions(null)).toEqual([])
    expect(normalizePermissions(undefined)).toEqual([])
  })

  it('checks a normalized grant set and rejects unresolvable permissions', () => {
    const granted = new Set(['CHURCHES:READ', 'MEMBERS:UPDATE'])
    expect(hasNormalizedPermission(granted, 'can_read_church')).toBe(true)
    expect(hasNormalizedPermission(granted, 'MEMBERS:UPDATE')).toBe(true)
    expect(hasNormalizedPermission(granted, 'CHURCHES:DELETE')).toBe(false)
    expect(hasNormalizedPermission(granted, '')).toBe(false)
    expect(hasNormalizedPermission(granted, '   ')).toBe(false)
    expect(hasNormalizedPermission(granted, null)).toBe(false)
    expect(hasNormalizedPermission(granted, undefined)).toBe(false)
    expect(hasNormalizedPermission(granted, {})).toBe(false)
    expect(hasNormalizedPermission(granted, { resource: 'church' })).toBe(false)
  })

  it('handles empty requirements, missing grants and invalid requirements', () => {
    expect(hasPermission(null, [])).toBe(true)
    expect(hasPermission(undefined, 'CHURCHES:READ')).toBe(false)
    expect(hasPermission(null, 'CHURCHES:READ')).toBe(false)
    expect(hasPermission(['CHURCHES:READ'], '')).toBe(false)
    expect(hasPermission(['CHURCHES:READ'], ['CHURCHES:READ', '   '])).toBe(false)
    expect(hasAnyPermission(null, [])).toBe(true)
    expect(hasAnyPermission(['CHURCHES:READ'], [])).toBe(true)
    expect(hasAnyPermission(null, ['CHURCHES:READ'])).toBe(false)
    expect(hasAnyPermission(['CHURCHES:READ'], ['   '])).toBe(false)
  })
})
