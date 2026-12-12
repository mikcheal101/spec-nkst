'use strict';

/**
 * E2E-only HTTP bridge for the mobile giving Detox spec.
 *
 * The mobile app speaks to one origin (`EXPO_PUBLIC_API_BASE_URL`). Its normal
 * origin is api-service (:82), which has no `/api/v1/contributions` route, and
 * contributions-service (:85) does not decode real member JWTs. This bridge
 * keeps production auth untouched:
 *
 * - `/api/v1/contributions*` -> contributions-service (:85) with the seeded
 *   church-1 identity (`Authorization: Bearer test-member-token`) plus the
 *   mTLS identity headers the service's MtlsAuthFilter requires when TLS
 *   terminates upstream.
 * - every other path -> api-service (:82), headers unchanged, so the app's
 *   real member session keeps working for tier/member reads.
 *
 * Limitation: a give is attributed to the seeded church-1 test member
 * (`member-1`), not to the member signed in on the device. This is a test
 * seam only; it must never run outside the E2E compose override.
 *
 * Env: PORT (default 8080), API_UPSTREAM (http://api-service:82),
 * CONTRIB_UPSTREAM (http://contributions-service:85),
 * CONTRIB_TEST_TOKEN (test-member-token), CONTRIB_SERVICE_NAME
 * (mobile-e2e-bridge).
 */

const http = require('http');

const PORT = Number(process.env.PORT || 8080);
const API_UPSTREAM = process.env.API_UPSTREAM || 'http://api-service:82';
const CONTRIB_UPSTREAM = process.env.CONTRIB_UPSTREAM || 'http://contributions-service:85';
const CONTRIB_TEST_TOKEN = process.env.CONTRIB_TEST_TOKEN || 'test-member-token';
const CONTRIB_SERVICE_NAME = process.env.CONTRIB_SERVICE_NAME || 'mobile-e2e-bridge';
const CONTRIB_PREFIX = '/api/v1/contributions';

/** True for the member giving paths the contributions service owns. */
function isContributionsPath(url) {
  return url === CONTRIB_PREFIX || url.startsWith(`${CONTRIB_PREFIX}/`) || url.startsWith(`${CONTRIB_PREFIX}?`);
}

/** Copies request headers and rewrites only the ones the route needs. */
function headersFor(request, target, contributions) {
  const headers = { ...request.headers };
  delete headers.host;
  headers.host = target.host;
  if (contributions) {
    headers.authorization = `Bearer ${CONTRIB_TEST_TOKEN}`;
    headers['x-ssl-client-verified'] = 'SUCCESS';
    headers['x-ssl-client-cn'] = CONTRIB_SERVICE_NAME;
  }
  return headers;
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
    },
    (upstreamResponse) => {
      response.writeHead(upstreamResponse.statusCode || 502, upstreamResponse.headers);
      upstreamResponse.pipe(response);
    },
  );
  upstream.on('error', (error) => {
    if (!response.headersSent) {
      response.writeHead(502, { 'content-type': 'application/json' });
    }
    response.end(
      JSON.stringify({ code: 'BRIDGE_UPSTREAM_UNAVAILABLE', message: error.message, target: target.href }),
    );
  });
  request.pipe(upstream);
}

const server = http.createServer(proxy);
server.listen(PORT, '0.0.0.0', () => {
  process.stdout.write(
    `mobile-api-bridge listening on :${PORT} contributions->${CONTRIB_UPSTREAM} other->${API_UPSTREAM}\n`,
  );
});
