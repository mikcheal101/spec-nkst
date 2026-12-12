#!/usr/bin/env node
/**
 * Config-only guard for the compose rate-limit budgets.
 *
 * Renders the compose configuration twice (no containers are created):
 *   - docker-compose.yaml                           -> production defaults
 *   - docker-compose.yaml + docker-compose.e2e.yaml -> E2E throughput overrides
 *
 * and asserts the api-service and announcement budgets in each render. Exits 1
 * naming the service, variable and expected/actual value on any mismatch.
 *
 * Requires only `docker` (Compose v2 `config --format json`); no running stack.
 */
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const repoRoot = join(dirname(fileURLToPath(import.meta.url)), '..')

// Compose declares these with `:?` guards, so even a config render needs a value.
// Harmless placeholders keep this check independent of a real .env file.
const childEnv = {
  ...process.env,
  DB_PASSWORD: 'compose-check-placeholder',
  DB_ROOT_PASSWORD: 'compose-check-placeholder',
  JWT_SECRET: 'compose-check-placeholder',
  INTERNAL_AUTH_TOKEN: 'compose-check-placeholder',
  AUTH_BACKFILL_LEGACY_ROOT_PASSWORD: 'compose-check-placeholder',
  PAYSTACK_SECRET_KEY: 'compose-check-placeholder',
  PAYSTACK_WEBHOOK_SECRET: 'compose-check-placeholder',
  // An exported-but-empty variable wins over `.env` and, because the compose file
  // uses `${VAR:-default}`, forces the production default to be rendered.
  APP_RATE_LIMIT_BUDGET_PER_MINUTE: '',
  APP_RATE_LIMIT_SEARCH_BUDGET_PER_MINUTE: '',
}
// A stray COMPOSE_FILE would silently add/remove files from the render.
delete childEnv.COMPOSE_FILE

const MODES = [
  {
    label: 'base docker-compose.yaml',
    files: ['docker-compose.yaml'],
    expected: {
      'api-service': {
        APP_RATE_LIMIT_BUDGET_PER_MINUTE: 120,
        APP_RATE_LIMIT_SEARCH_BUDGET_PER_MINUTE: 600,
      },
      announcement: { APP_RATE_LIMIT_BUDGET_PER_MINUTE: 120 },
    },
  },
  {
    label: 'E2E merge (docker-compose.yaml + docker-compose.e2e.yaml)',
    files: ['docker-compose.yaml', 'docker-compose.e2e.yaml'],
    expected: {
      'api-service': {
        APP_RATE_LIMIT_BUDGET_PER_MINUTE: 1200,
        APP_RATE_LIMIT_SEARCH_BUDGET_PER_MINUTE: 1200,
      },
      announcement: { APP_RATE_LIMIT_BUDGET_PER_MINUTE: 1200 },
    },
  },
]

function render(files) {
  const args = ['compose', ...files.flatMap((file) => ['-f', file]), 'config', '--format', 'json']
  try {
    return JSON.parse(
      execFileSync('docker', args, {
        cwd: repoRoot,
        env: childEnv,
        encoding: 'utf8',
        stdio: ['ignore', 'pipe', 'pipe'],
      }),
    )
  } catch (error) {
    const detail = [error.stderr, error.stdout].filter(Boolean).join('\n').trim()
    console.error(`error: \`docker ${args.join(' ')}\` failed.`)
    if (detail) console.error(detail)
    process.exit(1)
  }
}

const failures = []
const summary = []

for (const mode of MODES) {
  const rendered = render(mode.files)
  for (const [service, variables] of Object.entries(mode.expected)) {
    const environment = rendered.services?.[service]?.environment
    if (!environment) {
      failures.push(`${mode.label}: service "${service}" is missing from the render`)
      continue
    }
    for (const [variable, expected] of Object.entries(variables)) {
      const actual = environment[variable]
      summary.push(`${mode.label} :: ${service}.${variable} = ${actual}`)
      if (String(actual) !== String(expected)) {
        failures.push(
          `${mode.label}: service "${service}" variable ${variable} expected ${expected}, got ${actual}`,
        )
      }
    }
  }
}

console.log('Compose rate-limit budgets:')
for (const line of summary) console.log(`  ${line}`)

if (failures.length > 0) {
  console.error('\nCompose rate-limit check FAILED:')
  for (const failure of failures) console.error(`  - ${failure}`)
  process.exit(1)
}

console.log('\nCompose rate-limit check passed: base is production (120/600), E2E merge is 1200/1200.')
