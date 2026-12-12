'use strict';

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

/**
 * Standard Member fixture for the Detox giving spec (runbook section 5).
 *
 * Mirrors the proven chain in e2e/tier-upgrade.e2e.js: admin guest create ->
 * first-login rotation -> member sign-in -> passport photo + complete profile
 * draft -> admin tier grant to STANDARD_MEMBER. Returns the permanent
 * credentials the device signs in with.
 *
 * Environment (no secrets hard-coded):
 * - API_BASE_URL (default http://localhost:82)
 * - AUTH_BASE_URL (default API_BASE_URL with :82 -> :81)
 * - ADMIN_TOKEN (required; church-admin or super-admin bearer)
 * - E2E_CHURCH_A_ID (required; church the guest joins)
 */

const fs = require('fs');
const path = require('path');

const API_BASE_URL = process.env.API_BASE_URL || 'http://localhost:82';
const AUTH_BASE_URL = process.env.AUTH_BASE_URL || API_BASE_URL.replace(':82', ':81');
const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const CHURCH_A_ID = process.env.E2E_CHURCH_A_ID || '';

function required(name, value) {
  if (!value) throw new Error(`${name} is required for the Standard Member fixture`);
  return value;
}

async function readJson(response) {
  const text = await response.text();
  if (!text) return {};
  try {
    return JSON.parse(text);
  } catch {
    return { raw: text };
  }
}

async function call(baseUrl, path, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json' };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(`${baseUrl}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return { httpStatus: response.status, json: await readJson(response) };
}

async function createGuest(label) {
  const uniqueTel = `+2349${String(Date.now()).slice(-7)}${Math.floor(Math.random() * 90 + 10)}`;
  const created = await call(API_BASE_URL, '/api/v1/members/guests', {
    method: 'POST',
    token: required('ADMIN_TOKEN', ADMIN_TOKEN),
    body: {
      churchId: required('E2E_CHURCH_A_ID', CHURCH_A_ID),
      tel: uniqueTel,
      firstName: 'Giving',
      lastName: `${label} ${Date.now()}`,
    },
  });
  valueExpect([200, 201]).toContain(created.httpStatus);
  const guest = created.json || {};
  valueExpect(guest.id).toBeDefined();
  valueExpect(guest.credential).toBeDefined();
  valueExpect(guest.credential.username).toBeDefined();
  valueExpect(guest.credential.temporaryPassword).toBeDefined();
  return {
    id: guest.id,
    username: guest.credential.username,
    temporaryPassword: guest.credential.temporaryPassword,
  };
}

async function rotatePassword(username, temporaryPassword) {
  const first = await call(AUTH_BASE_URL, '/api/v1/auth/first-login', {
    method: 'POST',
    body: { username, temporaryPassword },
  });
  valueExpect(first.httpStatus).toBe(200);
  const limited = first.json.accessToken || first.json.token;
  valueExpect(limited).toBeDefined();
  // 12+ chars, upper/lower/digit/symbol, no identity substrings.
  const password = `Qw7!Zx9#Km4$${Math.floor(Math.random() * 900000 + 100000)}`;
  const changed = await call(AUTH_BASE_URL, '/api/v1/auth/first-login/change-password', {
    method: 'POST',
    token: limited,
    body: { currentPassword: temporaryPassword, newPassword: password, confirmPassword: password },
  });
  valueExpect(changed.httpStatus).toBe(200);
  return password;
}

async function signIn(username, password) {
  const signed = await call(AUTH_BASE_URL, '/api/v1/auth/sign-in', {
    method: 'POST',
    body: { username, password },
  });
  valueExpect(signed.httpStatus).toBe(200);
  const token = signed.json.accessToken || signed.json.token;
  valueExpect(token).toBeDefined();
  return token;
}

async function uploadPhoto(token) {
  const buffer = fs.readFileSync(path.join(__dirname, '..', 'fixtures', 'valid.jpg'));
  const form = new FormData();
  form.append('file', new File([buffer], 'valid.jpg', { type: 'image/jpeg' }));
  form.append('consent', 'true');
  form.append('idempotencyKey', `e2e-giving-photo-${Date.now()}`);
  const response = await fetch(`${API_BASE_URL}/api/v1/members/me/profile/photo`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}` },
    body: form,
  });
  const json = await readJson(response);
  valueExpect(response.status).toBe(201);
  valueExpect(json.photoId).toBeDefined();
  return json.photoId;
}

async function completeOnboarding(token, photoId) {
  const stamp = Date.now();
  const saved = await call(API_BASE_URL, '/api/v1/members/me/profile/draft', {
    method: 'PUT',
    token,
    body: {
      displayName: `E2E Giving ${stamp}`,
      email: `e2e-giving-${stamp}-${Math.floor(Math.random() * 1000000)}@example.com`,
      street: 'Plot 1 Church Road',
      city: 'Kampala',
      state: 'Central',
      country: 'Uganda',
      baptismStatus: 'baptized',
      baptismDate: '2020-05-01',
      baptismPlace: 'Kampala Cathedral',
      communicantStatus: 'communicant',
      communicantDate: '2021-06-15',
      communicantPlace: 'Kampala Cathedral',
      photoId,
    },
  });
  valueExpect(saved.httpStatus).toBe(200);
  valueExpect(saved.json.completionState).toBe('complete');
  valueExpect(saved.json.missingFields).toEqual([]);
}

/**
 * Provisions and upgrades one member. Returns { id, churchId, username,
 * password, token } with the tier already STANDARD_MEMBER.
 */
async function provisionStandardMember(label = 'Giving') {
  const guest = await createGuest(label);
  const password = await rotatePassword(guest.username, guest.temporaryPassword);
  const token = await signIn(guest.username, password);
  const photoId = await uploadPhoto(token);
  await completeOnboarding(token, photoId);
  const tier = await call(API_BASE_URL, '/api/v1/members/me/tier', { token });
  valueExpect(tier.httpStatus).toBe(200);
  valueExpect(tier.json.memberId).toBeDefined();
  valueExpect(tier.json.tier).toBe('GUEST');
  const granted = await call(API_BASE_URL, `/api/v1/members/${tier.json.memberId}/tier-upgrade`, {
    method: 'POST',
    token: required('ADMIN_TOKEN', ADMIN_TOKEN),
    body: { expectedVersion: tier.json.version == null ? 0 : tier.json.version },
  });
  valueExpect(granted.httpStatus).toBe(200);
  valueExpect(granted.json.afterTier).toBe('STANDARD_MEMBER');
  return {
    id: String(tier.json.memberId),
    churchId: tier.json.churchId,
    username: guest.username,
    password,
    token,
  };
}

module.exports = { provisionStandardMember };
