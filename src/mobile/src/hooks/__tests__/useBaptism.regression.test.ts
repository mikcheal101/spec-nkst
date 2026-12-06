/**
 * T029 (US3, tests-first prep): regression lock for the baptism hook contract.
 *
 * Intended contract (must hold before AND after the T032 fix):
 *   - initial state: isBaptised === false, baptismalNumber === ''
 *   - exposes setIsBaptised / setBaptismalNumber setters
 *   - clearing: setting baptised=false resets baptismalNumber to ''
 *   - returns { isBaptised, setIsBaptised, baptismalNumber, setBaptismalNumber }
 *
 * Known-broken baseline (T005): the hook file redeclares the `setIsBaptised`
 * binding (state setter shadowed by a wrapper -> TS2451 + self-recursion) and
 * carries a conflicting `export type { useBaptism }` re-export (TS2323/TS2484),
 * so the "compiles cleanly" gates below FAIL until T032 lands. That failure
 * IS the regression proof. The test itself only depends on node builtins, so
 * it compiles and runs on the stock Node 20.19.5 toolchain with no new deps
 * (package.json has no jest/vitest runner; see task notes).
 */
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const MOBILE_ROOT = '/Users/apple/code/nkst-sys/src/mobile';
const HOOK_FILE = join(MOBILE_ROOT, 'src', 'hooks', 'useBaptism.ts');
const TSC_BIN = join(MOBILE_ROOT, 'node_modules', 'typescript', 'bin', 'tsc');

function hookSource(): string {
  assert.ok(existsSync(HOOK_FILE), `hook file must exist: ${HOOK_FILE}`);
  return readFileSync(HOOK_FILE, 'utf8');
}

/** Count distinct `setIsBaptised` bindings (destructured setter + const wrapper). */
function setIsBaptisedBindingCount(src: string): number {
  const destructured = (src.match(/\[\s*isBaptised\s*,\s*setIsBaptised\s*\]/g) ?? []).length;
  const declared = (src.match(/(?:const|let|var)\s+setIsBaptised\s*=/g) ?? []).length;
  return destructured + declared;
}

describe('useBaptism regression (T029)', () => {
  it('locks initial state: isBaptised defaults to false', () => {
    assert.match(hookSource(), /useState\(false\)/, 'expected useState(false) for isBaptised');
  });

  it('locks initial state: baptismalNumber defaults to empty string', () => {
    assert.match(hookSource(), /useState\(''\)/, "expected useState('') for baptismalNumber");
  });

  it('locks clearing rule: un-setting baptised clears the baptismal number', () => {
    const src = hookSource();
    assert.match(src, /if\s*\(!value\)/, 'expected an if (!value) guard');
    assert.match(src, /setBaptismalNumber\(''\)/, "expected setBaptismalNumber('') reset");
  });

  it('locks return shape: { isBaptised, setIsBaptised, baptismalNumber, setBaptismalNumber }', () => {
    const src = hookSource();
    for (const key of ['isBaptised', 'setIsBaptised', 'baptismalNumber', 'setBaptismalNumber']) {
      assert.ok(src.includes(key), `expected returned key: ${key}`);
    }
  });

  it('REGRESSION GATE: exactly one setIsBaptised binding (no shadowed redeclare, TS2451)', () => {
    const count = setIsBaptisedBindingCount(hookSource());
    assert.equal(
      count,
      1,
      `expected exactly 1 setIsBaptised binding, found ${count} (wrapper shadows the state setter -> TS2451 + infinite self-recursion)`,
    );
  });

  it('REGRESSION GATE: no conflicting value/type double export of useBaptism (TS2323/TS2484)', () => {
    const src = hookSource();
    assert.ok(
      !src.includes('export type { useBaptism }'),
      'found conflicting `export type { useBaptism }` re-export of the hook value (TS2323/TS2484)',
    );
  });

  it('REGRESSION GATE: hook file typechecks cleanly under tsc --noEmit', () => {
    try {
      execFileSync(
        process.execPath,
        [
          TSC_BIN,
          '--noEmit',
          '--strict',
          '--skipLibCheck',
          '--target',
          'es2020',
          '--module',
          'commonjs',
          '--moduleResolution',
          'node',
          HOOK_FILE,
        ],
        { cwd: MOBILE_ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] },
      );
    } catch (err: unknown) {
      const e = err as { stdout?: unknown; stderr?: unknown; status?: unknown };
      assert.fail(
        `tsc --noEmit failed for ${HOOK_FILE} (status ${String(e.status)}):\n${String(e.stdout ?? '')}\n${String(e.stderr ?? '')}`,
      );
    }
  });
});
