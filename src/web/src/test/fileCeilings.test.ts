/**
 * File ceiling guard (feature 028-platform-stabilization, task T104). *
 * Article VIII ceilings use effective lines. An effective line is not blank
 * and is not a comment. Views hold to 180. Logic modules hold to 200. Test
 * modules hold to 300. Named exported functions in measurable logic modules
 * hold to 35 effective lines and estimated complexity 10.
 *
 * Scope covers members, audit, and contributions, plus the shared interface
 * primitives. Pages stay out of the strict gate.
 */
/* eslint-disable security/detect-non-literal-fs-filename, security/detect-unsafe-regex -- this gate intentionally scans repository files */
import { readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

const VIEW_CEILING = 180;
const LOGIC_CEILING = 200;
const TEST_CEILING = 300;
const FUNCTION_CEILING = 35;
const COMPLEXITY_CEILING = 10;

const here = path.dirname(fileURLToPath(import.meta.url));
const webRoot = path.resolve(here, '..', '..');
const srcRoot = path.join(webRoot, 'src');

interface FunctionStat {
  file: string;
  line: number;
  name: string;
  effective: number;
  complexity: number;
}

function displayName(absolute: string): string {
  return absolute.split(path.sep).join('/').replace(
    webRoot.split(path.sep).join('/'),
    '',
  ).replace(/^\//, '');
}

function stripBlockComments(source: string): string {
  return source.replace(/\/\*[\s\S]*?\*\//g, '');
}

function effectiveLineCount(source: string): number {
  let count = 0;
  for (const line of stripBlockComments(source).split('\n')) {
    const text = line.trim();
    if (text === '') continue;
    if (text.startsWith('//')) continue;
    if (text.startsWith('*')) continue;
    count += 1;
  }
  return count;
}

function estimateComplexity(body: string): number {
  const code = stripBlockComments(body)
    .split('\n')
    .filter((line) => {
      const text = line.trim();
      return text !== '' && !text.startsWith('//');
    })
    .join('\n')
    .replace(/"(?:[^"\\]|\\.)*"/g, '""')
    .replace(/'(?:[^'\\]|\\.)*'/g, '""')
    .replace(/`(?:[^`\\]|\\.)*`/g, '""');
  let complexity = 1;
  complexity += code.match(/\b(if|for|while|case|catch)\b/g)?.length ?? 0;
  complexity += code.match(/&&/g)?.length ?? 0;
  complexity += code.match(/\|\|/g)?.length ?? 0;
  complexity += code.match(/\?\?/g)?.length ?? 0;
  return complexity;
}

function listFiles(root: string): string[] {
  const found: string[] = [];
  for (const entry of readdirSync(root, { withFileTypes: true })) {
    const absolute = path.join(root, entry.name);
    if (entry.isDirectory()) {
      found.push(...listFiles(absolute));
    } else if (/\.(ts|tsx)$/.test(entry.name)) {
      found.push(absolute);
    }
  }
  return found;
}

function measureExportedFunctions(absolute: string): FunctionStat[] {
  const lines = readFileSync(absolute, 'utf8').split('\n');
  const stats: FunctionStat[] = [];
  for (let index = 0; index < lines.length; index += 1) {
    const head = lines[index];
    const match = /^\s*export\s+(async\s+)?function\s+(\w+)/.exec(head);
    if (!match) continue;
    let depth = 0;
    let started = false;
    let end = index;
    for (let row = index; row < lines.length; row += 1) {
      for (const char of lines[row]) {
        if (char === '{') {
          depth += 1;
          started = true;
        } else if (char === '}') {
          depth -= 1;
        }
      }
      if (started && depth <= 0) {
        end = row;
        break;
      }
    }
    const body = lines.slice(index, end + 1).join('\n');
    stats.push({
      file: displayName(absolute),
      line: index + 1,
      name: match[2],
      effective: effectiveLineCount(body),
      complexity: estimateComplexity(body),
    });
  }
  return stats;
}

function viewFiles(): string[] {
  const roots = [
    'features/members/components',
    'features/audit/components',
    'features/contributions/components',
  ].map((dir) => path.join(srcRoot, dir));
  const files = roots.flatMap((root) =>
    listFiles(root).filter(
      (file) =>
        file.endsWith('.tsx') && !file.includes('__tests__') && !file.includes('.test.'),
    ),
  );
  const uiViews = listFiles(path.join(srcRoot, 'components/ui')).filter(
    (file) =>
      file.endsWith('.tsx') && !file.includes('__tests__') && !file.includes('.test.'),
  );
  return [...files, ...uiViews];
}

function logicFiles(): string[] {
  const roots = [
    'features/members/hooks',
    'features/members/api',
    'features/members/validation',
    'features/audit/hooks',
    'features/audit/api',
    'features/contributions/hooks',
    'features/contributions/api',
    'features/contributions/logic',
  ].map((dir) => path.join(srcRoot, dir));
  const files = roots.flatMap((root) =>
    listFiles(root).filter(
      (file) => !file.includes('__tests__') && !file.includes('.test.'),
    ),
  );
  return [
    ...files,
    path.join(srcRoot, 'components/ui/useDropdown.ts'),
    path.join(srcRoot, 'components/ui/useFocusTrap.ts'),
  ];
}

function testFiles(): string[] {
  return listFiles(srcRoot).filter(
    (file) =>
      /\.test\.(ts|tsx)$/.test(file) &&
      (file.includes('features/members') ||
        file.includes('features/audit') ||
        file.includes('features/contributions') ||
        file.includes('components/ui')),
  );
}

function functionFiles(): string[] {
  const roots = [
    'features/contributions/logic',
    'features/members/validation',
    'features/members/api',
    'features/audit/api',
    'features/contributions/api',
  ].map((dir) => path.join(srcRoot, dir));
  return [
    ...roots.flatMap((root) =>
      listFiles(root).filter((file) => file.endsWith('.ts') && !file.includes('.test.')),
    ),
    path.join(srcRoot, 'features/audit/hooks/trailFilters.ts'),
    path.join(srcRoot, 'components/ui/useDropdown.ts'),
    path.join(srcRoot, 'components/ui/useFocusTrap.ts'),
  ];
}

describe('ceiling counters', () => {
  it('ignores blank lines and full line comments', () => {
    const source = '// Title\n\nexport const value = 1;\n   \n// End\n';
    expect(effectiveLineCount(source)).toBe(1);
  });

  it('ignores block comments', () => {
    const source = '/* Block\n * line\n */\nexport const value = 1;\n';
    expect(effectiveLineCount(source)).toBe(1);
  });

  it('counts branches for complexity', () => {
    const body = 'export function check(a: boolean, b: boolean) {\nif (a && b) {\nreturn 1;\n}\nreturn 0;\n}';
    expect(estimateComplexity(body)).toBe(3);
  });
});

describe('file ceilings for stabilized features', () => {
  it('holds views to 180 effective lines', () => {
    const violations = viewFiles()
      .map((file) => ({ file: displayName(file), effective: effectiveLineCount(readFileSync(file, 'utf8')) }))
      .filter((row) => row.effective > VIEW_CEILING);
    expect(violations, `Views over ${VIEW_CEILING}: ${JSON.stringify(violations)}`).toEqual([]);
  });

  it('holds logic modules to 200 effective lines', () => {
    const violations = logicFiles()
      .map((file) => ({ file: displayName(file), effective: effectiveLineCount(readFileSync(file, 'utf8')) }))
      .filter((row) => row.effective > LOGIC_CEILING);
    expect(violations, `Logic over ${LOGIC_CEILING}: ${JSON.stringify(violations)}`).toEqual([]);
  });

  it('holds test modules to 300 effective lines', () => {
    const violations = testFiles()
      .map((file) => ({ file: displayName(file), effective: effectiveLineCount(readFileSync(file, 'utf8')) }))
      .filter((row) => row.effective > TEST_CEILING);
    expect(violations, `Tests over ${TEST_CEILING}: ${JSON.stringify(violations)}`).toEqual([]);
  });
});

describe('function ceilings for measurable logic', () => {
  it('holds exported functions to 35 lines and complexity 10', () => {
    const violations = functionFiles()
      .flatMap(measureExportedFunctions)
      .filter((stat) => stat.effective > FUNCTION_CEILING || stat.complexity > COMPLEXITY_CEILING);
    expect(
      violations,
      `Functions over ${FUNCTION_CEILING} lines or ${COMPLEXITY_CEILING} complexity: ${JSON.stringify(violations)}`,
    ).toEqual([]);
  });

  it('holds this guard to the 300 line test ceiling', () => {
    const self = readFileSync(fileURLToPath(import.meta.url), 'utf8');
    expect(effectiveLineCount(self)).toBeLessThanOrEqual(TEST_CEILING);
  });
});
