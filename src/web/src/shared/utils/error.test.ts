import { describe, expect, it } from 'vitest'
import { ApiError, getActionableErrorMessage, getErrorMessage, isConflictError } from './error'

describe('009 standardized error mapping', () => {
  it('preserves plain messages for legacy callers', () => {
    expect(getErrorMessage('string error')).toBe('string error')
    expect(getErrorMessage(new Error('boom'))).toBe('boom')
    expect(getErrorMessage(null, 'fallback')).toBe('fallback')
    expect(isConflictError(new Error('ASSIGNMENT_DUPLICATE'))).toBe(true)
  })

  it('carries structured ErrorResponse metadata on ApiError', () => {
    const err = new ApiError('denied', {
      status: 403,
      code: 'AUTHZ_FORBIDDEN',
      correlationId: 'corr-123',
      retryAfter: '60',
      details: { target: 'church:2' },
    })
    expect(err).toBeInstanceOf(Error)
    expect(err.name).toBe('ApiError')
    expect(err.status).toBe(403)
    expect(err.code).toBe('AUTHZ_FORBIDDEN')
    expect(err.correlationId).toBe('corr-123')
    expect(err.retryAfter).toBe('60')
    expect(err.details).toEqual({ target: 'church:2' })
  })

  it('provides actionable guidance for stale scope, conflict, authz, authn and throttling', () => {
    expect(getActionableErrorMessage(new ApiError('denied', { code: 'AUTHZ_STALE_SCOPE', status: 403 })))
      .toMatch(/permissions changed/i)
    expect(getActionableErrorMessage(new ApiError('already exists', { code: 'SUBCHURCH_DUPLICATE', status: 409 })))
      .toMatch(/No duplicate record was created/)
    expect(getActionableErrorMessage(new ApiError('denied', { status: 403 })))
      .toMatch(/not authorized/i)
    expect(getActionableErrorMessage(new ApiError('expired', { status: 401 })))
      .toMatch(/Sign in again/i)
    expect(getActionableErrorMessage(new ApiError('slow down', { status: 429, retryAfter: '30' })))
      .toMatch(/30 seconds/)
    expect(getActionableErrorMessage(new ApiError('bad name', { status: 400 })))
      .toMatch(/check the highlighted information/i)
  })
})
