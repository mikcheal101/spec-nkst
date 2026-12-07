/**
 * T030 (US3, tests-first prep): regression lock for RegistrationScreen behavior.
 *
 * Intended render/behavior contract (must hold before AND after the T033 fix):
 *   - renders the "Register" title
 *   - username + password inputs, church list (FlatList), baptism Switch
 *   - baptismal-number field shown/required when baptised
 *   - required-fields validation, double-tap guard, Dashboard nav on success
 *
 * Known-broken baseline (T005): the screen imports unresolvable
 * `./featureFlags` and `./hooks/useBaptism` modules (TS2307), uses undeclared
 * username/password/selectedChurchId state (TS2304/TS18004), calls a missing
 * `navigation.replace` (TS2339), and passes a bad Switch trackColor (TS2559),
 * so the "imports resolve / state declared / compiles cleanly" gates below
 * FAIL until T033 lands. That failure IS the regression proof (the missing
 * modules mean an import-time test would fail too, so this file asserts on
 * source + tsc and only depends on node builtins: no jest/vitest exists in
 * package.json, runs on the stock Node 20.19.5 toolchain).
 */
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';

const MOBILE_ROOT = '/Users/apple/code/nkst-sys/src/mobile';
const SCREEN_FILE = join(MOBILE_ROOT, 'src', 'screens', 'RegistrationScreen.tsx');
const TSC_BIN = join(MOBILE_ROOT, 'node_modules', 'typescript', 'bin', 'tsc');

function screenSource(): string {
  assert.ok(existsSync(SCREEN_FILE), `screen file must exist: ${SCREEN_FILE}`);
  return readFileSync(SCREEN_FILE, 'utf8');
}

/** Resolve a relative import specifier from the screen dir (ts/tsx/js + index). */
function resolvesFromScreen(spec: string): boolean {
  if (!spec.startsWith('.')) return true; // bare/package import: out of scope for this gate
  const base = resolve(dirname(SCREEN_FILE), spec);
  const candidates = [
    `${base}.ts`,
    `${base}.tsx`,
    `${base}.js`,
    `${base}.jsx`,
    join(base, 'index.ts'),
    join(base, 'index.tsx'),
  ];
  return candidates.some(existsSync);
}

function relativeImports(src: string): string[] {
  const specs: string[] = [];
  const re = /(?:import|export)[^'"]*from\s*['"]([^'"]+)['"]/g;
  let m: RegExpExecArray | null;
  while ((m = re.exec(src)) !== null) specs.push(m[1]);
  const sideEffect = /import\s*['"]([^'"]+)['"]/g;
  while ((m = sideEffect.exec(src)) !== null) specs.push(m[1]);
  return [...new Set(specs)];
}

describe('RegistrationScreen regression (T030)', () => {
  it('locks render: Register title', () => {
    assert.match(screenSource(), />Register</, 'expected the Register title');
  });

  it('locks render: username + password inputs', () => {
    const src = screenSource();
    assert.match(src, /Username \(phone\/card number\)/, 'expected username placeholder');
    assert.match(src, /placeholder="Password"/, 'expected password placeholder');
  });

  it('locks render: church list via ScrollView plus map', () => {
    const src = screenSource();
    assert.ok(src.includes('ScrollView'), 'expected a ScrollView church list container');
    assert.match(src, /churches\.map/, 'expected churches.map rendering');
    assert.ok(src.includes('Lagos Island Church'), 'expected seeded church data');
    const scrollStart = src.indexOf('<ScrollView');
    const scrollEnd = src.indexOf('</ScrollView>');
    assert.ok(scrollStart !== -1 && scrollEnd > scrollStart, 'expected a ScrollView block');
    const insideScroll = src.slice(scrollStart, scrollEnd);
    assert.ok(!insideScroll.includes('FlatList'), 'expected no FlatList inside ScrollView');
  });

  it('locks render: baptism Switch bound to isBaptised', () => {
    const src = screenSource();
    assert.ok(src.includes('Switch'), 'expected a Switch');
    assert.match(src, /value=\{isBaptised\}/, 'expected Switch value={isBaptised}');
  });

  it('locks behavior: baptismal number required when baptised', () => {
    assert.match(
      screenSource(),
      /Baptismal number is required when baptized/,
      'expected baptised-without-number validation message',
    );
  });

  it('locks behavior: required-fields validation', () => {
    assert.match(
      screenSource(),
      /Please fill in all required fields/,
      'expected required-fields validation message',
    );
  });

  it('locks behavior: double-tap guard + Dashboard navigation on success', () => {
    const src = screenSource();
    assert.ok(src.includes('Double tap detected'), 'expected double-tap guard');
    assert.match(src, /navigation\.replace\('Dashboard'\)/, 'expected Dashboard navigation');
  });

  it('REGRESSION GATE: every relative import resolves (TS2307)', () => {
    const src = screenSource();
    const broken = relativeImports(src).filter(s => s.startsWith('.') && !resolvesFromScreen(s));
    assert.deepEqual(
      broken,
      [],
      `unresolvable relative imports (TS2307): ${broken.join(', ') || '(none)'}`,
    );
  });

  it('REGRESSION GATE: form state is declared (username/password/selectedChurchId, TS2304)', () => {
    const src = screenSource();
    for (const pair of [
      ['username', 'setUsername'],
      ['password', 'setPassword'],
      ['selectedChurchId', 'setSelectedChurchId'],
    ]) {
      assert.match(
        src,
        // eslint-disable-next-line security/detect-non-literal-regexp -- test-only dynamic pattern over fixed pair names
        new RegExp(`const\\s*\\[\\s*${pair[0]}\\s*,\\s*${pair[1]}\\s*\\]`),
        `expected declared state: const [${pair[0]}, ${pair[1]}]`,
      );
    }
  });

  it('REGRESSION GATE: screen file typechecks cleanly under tsc --noEmit', () => {
    try {
      execFileSync(
        process.execPath,
        [
          TSC_BIN,
          '--noEmit',
          '--strict',
          '--jsx',
          'react-jsx',
          '--esModuleInterop',
          '--skipLibCheck',
          '--target',
          'es2020',
          '--module',
          'esnext',
          '--moduleResolution',
          'bundler',
          SCREEN_FILE,
        ],
        { cwd: MOBILE_ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] },
      );
    } catch (err: unknown) {
      const e = err as { stdout?: unknown; stderr?: unknown; status?: unknown };
      assert.fail(
        `tsc --noEmit failed for ${SCREEN_FILE} (status ${String(e.status)}):\n${String(e.stdout ?? '')}\n${String(e.stderr ?? '')}`,
      );
    }
  });
});
