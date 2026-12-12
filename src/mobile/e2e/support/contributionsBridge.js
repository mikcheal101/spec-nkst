'use strict';

// Detox's Jest environment overrides the global expect with element
// matchers, so value assertions import the Jest expect explicitly.
const { expect: valueExpect } = require('@jest/globals');

/**
 * Contributions/ Paystack-stub helpers for the Detox giving spec.
 *
 * Reuses the E2E stack from specs/022-contributions-service/e2e-runbook.md:
 * - contributions-service on CONTRIB_BASE_URL (default http://localhost:85)
 * - Paystack WireMock stub on PAYSTACK_STUB_ADMIN_URL (default
 *   http://localhost:8085) whose request journal carries the gateway
 *   reference the app never renders for a checkout.
 *
 * The service's documented test identities (CallerBinding) stand in for mTLS
 * service identity when TLS terminates upstream. They are not secrets.
 * PAYSTACK_WEBHOOK_SECRET defaults to the public E2E stub value documented in
 * e2e/contributions/env.e2e.example, never a real secret.
 */

const { createHmac } = require('crypto');

const CONTRIB_BASE_URL = (process.env.CONTRIB_BASE_URL || 'http://localhost:85').replace(/\/+$/, '');
const CONTRIB_API = `${CONTRIB_BASE_URL}/api/v1`;
const STUB_ADMIN_URL = (process.env.PAYSTACK_STUB_ADMIN_URL || 'http://localhost:8085').replace(/\/+$/, '');
const MEMBER_TOKEN = process.env.CONTRIB_MEMBER_TOKEN || 'test-member-token';
const ADMIN_TOKEN = process.env.CONTRIB_ADMIN_TOKEN || 'test-admin-token';
const WEBHOOK_SECRET = process.env.PAYSTACK_WEBHOOK_SECRET || 'whsec_test_e2e_stub';

const MTLS_HEADERS = {
  'x-ssl-client-verified': 'SUCCESS',
  'x-ssl-client-cn': 'mobile-e2e-spec',
};

async function readJson(response) {
  const text = await response.text();
  if (!text) return {};
  try {
    return JSON.parse(text);
  } catch {
    return { raw: text };
  }
}

async function contrib(path, { method = 'GET', token = null, body } = {}) {
  const headers = { 'content-type': 'application/json', ...MTLS_HEADERS };
  if (token) headers.authorization = `Bearer ${token}`;
  const response = await fetch(`${CONTRIB_API}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return { httpStatus: response.status, json: await readJson(response) };
}

/** Deactivates every active church-1 category so the sheet shows one pill. */
async function resetCategories() {
  const listed = await contrib('/admin/categories', { token: ADMIN_TOKEN });
  valueExpect(listed.httpStatus).toBe(200);
  for (const row of listed.json) {
    if (!row.active) continue;
    const off = await contrib(`/admin/categories/${row.id}`, {
      method: 'DELETE',
      token: ADMIN_TOKEN,
    });
    valueExpect(off.httpStatus).toBe(200);
    valueExpect(off.json.active).toBe(false);
  }
}

/** Seeds one active church-1 category as test-admin-token. */
async function seedCategory(name) {
  const created = await contrib('/admin/categories', {
    method: 'POST',
    token: ADMIN_TOKEN,
    body: { name, type: 'tithe', currency: 'NGN', active: true },
  });
  valueExpect(created.httpStatus).toBe(201);
  valueExpect(created.json.id).toBeDefined();
  return { id: String(created.json.id), name: created.json.name };
}

/** Member discovery through the same identity the mobile bridge uses. */
async function memberCategories() {
  const listed = await contrib('/contributions/categories', { token: MEMBER_TOKEN });
  valueExpect(listed.httpStatus).toBe(200);
  return listed.json;
}

/** Stub journal entries, newest first, for POST /transaction/initialize. */
async function initializeRequests() {
  const response = await fetch(`${STUB_ADMIN_URL}/__admin/requests`);
  valueExpect(response.status).toBe(200);
  const journal = await response.json();
  return journal.requests
    .map((entry) => entry.request)
    .filter((request) => request.method === 'POST' && request.url === '/transaction/initialize')
    .map((request) => {
      let body = {};
      try {
        body = JSON.parse(request.body || '{}');
      } catch {
        body = {};
      }
      return { loggedDate: request.loggedDate, ...body };
    })
    .sort((left, right) => right.loggedDate - left.loggedDate);
}

/**
 * Newest initialize call logged at or after `since` (epoch ms). Exactly one
 * new checkout is expected per give; more than one is a strict failure.
 */
async function checkoutSince(since) {
  const fresh = (await initializeRequests()).filter((entry) => entry.loggedDate >= since);
  valueExpect(fresh).toHaveLength(1);
  valueExpect(fresh[0].reference).toBeDefined();
  valueExpect(fresh[0].amount).toBeDefined();
  valueExpect(fresh[0].currency).toBeDefined();
  return fresh[0];
}

/** Stub journal paths, for settlement evidence. */
async function verifyPaths() {
  const response = await fetch(`${STUB_ADMIN_URL}/__admin/requests`);
  valueExpect(response.status).toBe(200);
  const journal = await response.json();
  return journal.requests
    .map((entry) => entry.request)
    .filter((request) => request.method === 'GET' && request.url.startsWith('/transaction/verify/'))
    .map((request) => request.url);
}

/**
 * Sends one HMAC-SHA512 charge.success webhook. The signature is hex over
 * the exact body bytes with the Paystack webhook secret.
 */
async function sendChargeSuccess({ reference, amountMinor, currency }) {
  const body = JSON.stringify({
    event: 'charge.success',
    data: {
      id: Math.floor(Date.now() / 1000),
      reference,
      amount: amountMinor,
      currency,
      status: 'success',
    },
  });
  const signature = createHmac('sha512', WEBHOOK_SECRET).update(body).digest('hex');
  const response = await fetch(`${CONTRIB_API}/internal/webhooks/paystack`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'x-paystack-signature': signature,
      ...MTLS_HEADERS,
    },
    body,
  });
  return { httpStatus: response.status, signature };
}

module.exports = {
  resetCategories,
  seedCategory,
  memberCategories,
  initializeRequests,
  checkoutSince,
  verifyPaths,
  sendChargeSuccess,
};
