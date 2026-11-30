import { describe, expect, it } from 'vitest'
import { ApiError, getActionableErrorMessage, getErrorMessage, isConflictError, parseRetryAfterSeconds } from './error'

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

  it('covers legacy message shapes and fallbacks', () => {
    expect(getErrorMessage(undefined)).toBe('Something went wrong')
    expect(getErrorMessage(0)).toBe('Something went wrong')
    expect(getErrorMessage({ message: 'legacy message' })).toBe('legacy message')
    expect(getErrorMessage({ error: 'nested error' })).toBe('nested error')
    expect(getErrorMessage({ data: { message: 'data message' } })).toBe('data message')
    expect(getErrorMessage({}, 'custom fallback')).toBe('custom fallback')
    expect(getErrorMessage({ message: 'empty message' })).toBe('empty message')
  })

  it('covers code-only and status-only actionable mappings', () => {
    expect(getActionableErrorMessage({ code: 'SUBCHURCH_DUPLICATE' })).toMatch(/No duplicate record was created/)
    expect(getActionableErrorMessage({ code: 'AUTHZ_FORBIDDEN' })).toMatch(/not authorized/i)
    expect(getActionableErrorMessage({ code: 'UNAUTHORIZED' })).toMatch(/Sign in again/i)
    expect(getActionableErrorMessage({ code: 'ROLE_REVOKED' })).toMatch(/permissions changed/i)
    expect(getActionableErrorMessage({ code: 'RATE_LIMIT' })).toMatch(/Please wait before retrying/)
    expect(getActionableErrorMessage({ code: 'VALIDATION_FAILED', message: 'invalid' })).toMatch(/highlighted information/)
    expect(getActionableErrorMessage({ code: 'SOMETHING_ELSE', message: 'plain' })).toBe('plain')
  })

  it('detects every conflict phrasing', () => {
    expect(isConflictError(new Error('409 conflict'))).toBe(true)
    expect(isConflictError('Duplicate entry')).toBe(true)
    expect(isConflictError('Church already exists')).toBe(true)
    expect(isConflictError('validation failed')).toBe(false)
    expect(isConflictError(null)).toBe(false)
  })

  it('parses Retry-After delta-seconds and HTTP-date values exactly', () => {
    const now = Date.parse('2026-11-30T00:00:00.000Z')
    expect(parseRetryAfterSeconds('45', now)).toBe(45)
    expect(parseRetryAfterSeconds(new Date(now + 90_000).toUTCString(), now)).toBe(90)
    expect(parseRetryAfterSeconds(new Date(now - 5_000).toUTCString(), now)).toBe(0)
    expect(parseRetryAfterSeconds('not-a-date', now)).toBeNull()
    expect(parseRetryAfterSeconds(null, now)).toBeNull()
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
    const httpDate = new Date(Date.now() + 60_000).toUTCString()
    expect(getActionableErrorMessage(new ApiError('slow down', { status: 429, retryAfter: httpDate })))
      .toMatch(/Try again in \d+ seconds/)
    expect(getActionableErrorMessage(new ApiError('bad name', { status: 400 })))
      .toMatch(/check the highlighted information/i)
  })
})
