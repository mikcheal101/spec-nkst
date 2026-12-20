import { beforeEach, describe, expect, it, vi } from 'vitest'

const listMock = vi.fn()

vi.mock('../../../services/api', () => ({
  peopleApi: { list: (...args: unknown[]) => listMock(...args) },
}))

import { findExistingMemberByPhone } from '../api/memberLookup'

function row(id: number, churchId: number, tel = '08012345678') {
  return { id, firstName: 'Sam', lastName: `Member${id}`, tel, church: { id: churchId, name: `Church ${churchId}` } }
}

function pageResponse(content: unknown[]) {
  return { data: { content, totalPages: 1, totalElements: content.length } }
}

beforeEach(() => {
  listMock.mockReset()
})

describe('findExistingMemberByPhone church scope', () => {
  it('returns only the row in the requested church when both churches share a phone', async () => {
    listMock.mockResolvedValueOnce(pageResponse([row(2, 2), row(1, 1)]))
    const found = await findExistingMemberByPhone('080-1234-5678', '1')
    expect(listMock).toHaveBeenCalledWith({ search: '08012345678', size: 5 })
    expect(found?.id).toBe(1)
    expect(found?.church?.id).toBe(1)
  })

  it('returns null when the only phone match belongs to another church', async () => {
    listMock.mockResolvedValueOnce(pageResponse([row(2, 2)]))
    await expect(findExistingMemberByPhone('08012345678', '1')).resolves.toBeNull()
  })

  it('returns the phone match when no church scope is given', async () => {
    listMock.mockResolvedValueOnce(pageResponse([row(2, 2)]))
    const found = await findExistingMemberByPhone('08012345678')
    expect(found?.id).toBe(2)
  })

  it('returns null for a blank phone without calling the API', async () => {
    await expect(findExistingMemberByPhone('---', '1')).resolves.toBeNull()
    expect(listMock).not.toHaveBeenCalled()
  })

  it('returns null when the lookup fails', async () => {
    listMock.mockResolvedValueOnce({ error: { message: 'down' } })
    await expect(findExistingMemberByPhone('08012345678', '1')).resolves.toBeNull()
  })
})
