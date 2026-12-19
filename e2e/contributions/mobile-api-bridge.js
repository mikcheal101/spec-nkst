'use strict';

/**
 * >>> E2E-ONLY HTTP bridge for the mobile giving Detox spec. <<<
 *
 * NEVER run this outside the E2E compose override (docker-compose.e2e.yaml).
 * It mints a fixed test identity and bypasses production auth semantics, so
 * it must never be deployed, never be reachable beyond localhost, and never
 * point at a real host.
 *
 * The mobile app speaks to one origin (`EXPO_PUBLIC_API_BASE_URL`). Its normal
 * origin is api-service (:82), which has no `/api/v1/contributions` route, and
 * contributions-service (:85) does not decode real member JWTs. This bridge
 * keeps production auth untouched:
 *
 * - `/api/v1/contributions*` -> contributions-service (:85) with the seeded
 *   church-1 identity (`Authorization: Bearer <CONTRIB_TEST_TOKEN>`) plus the
 *   mTLS identity headers the service's MtlsAuthFilter requires when TLS
 *   terminates upstream.
 * - every other path -> api-service (:82), headers unchanged except stripped
 *   identity/spoof headers (see below), so the app's real member session
 *   keeps working for tier/member reads.
 *
 * Limitation: a give is attributed to the seeded church-1 test member
 * (`member-1`), not to the member signed in on the device. This is a test
 * seam only.
 *
 * Env (all required except PORT): PORT (default 8080),
 * API_UPSTREAM (http://api-service:82), CONTRIB_UPSTREAM
 * (http://contributions-service:85), CONTRIB_TEST_TOKEN (no default: the
 * process refuses to start without an explicit value), CONTRIB_SERVICE_NAME
 * (default mobile-e2e-bridge).
 */

const http = require('http');

const PORT = Number(process.env.PORT || 8080);
const API_UPSTREAM = process.env.API_UPSTREAM || 'http://api-service:82';
const CONTRIB_UPSTREAM = process.env.CONTRIB_UPSTREAM || 'http://contributions-service:85';
const CONTRIB_SERVICE_NAME = process.env.CONTRIB_SERVICE_NAME || 'mobile-e2e-bridge';
const CONTRIB_PREFIX = '/api/v1/contributions';
const UPSTREAM_TIMEOUT_MS = 10000;

// Fail fast: an E2E-only identity must be explicit, never a code default.
const CONTRIB_TEST_TOKEN = process.env.CONTRIB_TEST_TOKEN;
if (!CONTRIB_TEST_TOKEN || !CONTRIB_TEST_TOKEN.trim()) {
  process.stderr.write(
    'mobile-api-bridge: refusing to start without CONTRIB_TEST_TOKEN. '
      + 'Set it explicitly (E2E compose provides the test value).\n',
  );
  process.exit(1);
}

// Hop-by-hop headers must never be forwarded on a 1.1 proxy response.
const HOP_BY_HOP = new Set([
  'connection',
  'keep-alive',
  'proxy-authenticate',
  'proxy-authorization',
  'proxy-connection',
  'te',
  'trailer',
  'transfer-encoding',
  'upgrade',
]);

/** True for the member giving paths the contributions service owns. */
function isContributionsPath(url) {
  return url === CONTRIB_PREFIX || url.startsWith(`${CONTRIB_PREFIX}/`) || url.startsWith(`${CONTRIB_PREFIX}?`);
}

/** Copies request headers and rewrites only the ones the route needs. */
function headersFor(request, target, contributions) {
  const headers = { ...request.headers };
  // The bridge is the only writer of mTLS identity headers, so strip any
  // caller-supplied values on both routes: a spoofed mTLS identity never
  // passes through.
  for (const name of Object.keys(headers)) {
    if (name.toLowerCase().startsWith('x-ssl-client-')) {
      delete headers[name];
    }
  }
  delete headers.host;
  headers.host = target.host;
  if (contributions) {
    // This route carries the seeded test identity, so the caller's token is
    // replaced and never forwarded. Every other route keeps the caller's
    // Authorization so the app's real member session still works.
    delete headers.authorization;
    headers.authorization = `Bearer ${CONTRIB_TEST_TOKEN}`;
    headers['x-ssl-client-verified'] = 'SUCCESS';
    headers['x-ssl-client-cn'] = CONTRIB_SERVICE_NAME;
  }
  return headers;
}

/** Forwards the upstream status/body with hop-by-hop headers removed. */
function forward(upstreamResponse, response) {
  const headers = {};
  for (const [name, value] of Object.entries(upstreamResponse.headers)) {
    if (!HOP_BY_HOP.has(name.toLowerCase()) && value !== undefined) {
      headers[name] = value;
    }
  }
  response.writeHead(upstreamResponse.statusCode || 502, headers);
  upstreamResponse.pipe(response);
}

/** Generic 502: carries a fixed code only, never upstream details. */
function unavailable(response) {
  if (!response.headersSent) {
    response.writeHead(502, { 'content-type': 'application/json' });
  }
  response.end(JSON.stringify({ code: 'BRIDGE_UPSTREAM_UNAVAILABLE' }));
}

function proxy(request, response) {
  const contributions = isContributionsPath(request.url);
  const target = new URL(contributions ? CONTRIB_UPSTREAM : API_UPSTREAM);
  const upstream = http.request(
    {
      hostname: target.hostname,
      port: target.port,
      method: request.method,
      path: request.url,
      headers: headersFor(request, target, contributions),
      timeout: UPSTREAM_TIMEOUT_MS,
    },
    (upstreamResponse) => forward(upstreamResponse, response),
  );
  upstream.on('timeout', () => {
    upstream.destroy();
    unavailable(response);
  });
  upstream.on('error', () => {
    unavailable(response);
  });
  request.pipe(upstream);
}

const server = http.createServer(proxy);
server.listen(PORT, '0.0.0.0', () => {
  process.stdout.write(
    `mobile-api-bridge listening on :${PORT} contributions->${CONTRIB_UPSTREAM} other->${API_UPSTREAM}\n`,
  );
});
