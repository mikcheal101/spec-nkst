/**
 * Mobile import boundaries (028-platform-stabilization T106).
 *
 * Guards the feature-module shape enforced by eslint.config.js (T009):
 * composition (App, shell, navigation, screens) imports every feature only
 * through its barrel (features/<name>); inside a feature the flow is
 * one-way (views -> hooks -> api/validation leaves); no feature imports
 * another feature or composition; profile is consumed only via its barrel.
 *
 * Threat notes: hiding Contributions and verification screens from Guests
 * is UI only. The backend repeats the authorization check (403) on every
 * call, so these boundaries protect maintainability, never access control.
 * No secrets, tokens, or device identifiers appear here; the scan reads
 * import specifiers only.
 *
 * Runner: Jest. Test files are excluded from the scan, mirroring the
 * eslint ignores, so detector patterns in tests never flag themselves.
 */

import fs from 'fs';
import path from 'path';

const SRC_ROOT = path.resolve(__dirname, '..');
const COMPOSITION_DIRS = ['navigation', 'shell', 'screens'];
const APP_FILES = ['App.tsx', 'App.ts'];

type ViolationKind = 'deep' | 'cross-feature' | 'composition-dep' | 'layer';

interface ImportRef {
  readonly specifier: string;
  readonly typeOnly: boolean;
}

interface Violation {
  readonly file: string;
  readonly specifier: string;
  readonly kind: ViolationKind;
  readonly reason: string;
}

interface SyntheticCase {
  readonly source: string;
  readonly specifier: string;
  readonly typeOnly: boolean;
  readonly allowed: boolean;
}

function collectSources(dir: string, out: string[] = []): string[] {
  // eslint-disable-next-line security/detect-non-literal-fs-filename -- scanner walks the real tree
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (entry.name !== '__tests__') collectSources(full, out);
    } else if (isSourceFile(entry.name)) {
      out.push(full);
    }
  }
  return out;
}

function isSourceFile(name: string): boolean {
  if (!/\.tsx?$/.test(name)) return false;
  if (/\.test\.tsx?$/.test(name)) return false;
  return !/\.spec\.tsx?$/.test(name);
}

function extractImports(content: string): ImportRef[] {
  const quote = "'";
  const typePattern = '(?:import|export)\\s+type\\s[^;]*?from\\s*' + quote + '([^' + quote + ']+)' + quote;
  const valuePattern = '(?:import|export)(?!\\s+type\\b)[^;]*?from\\s*' + quote + '([^' + quote + ']+)' + quote;
  const sidePattern = 'import\\s*' + quote + '([^' + quote + ']+)' + quote;
  const refs: ImportRef[] = [];
  const typeRe = new RegExp(typePattern, 'g');
  let match: RegExpExecArray | null;
  while ((match = typeRe.exec(content)) !== null) {
    refs.push({ specifier: match[1] ?? '', typeOnly: true });
  }
  const scrubbed = content.replace(new RegExp(typePattern, 'g'), '');
  const valueRe = new RegExp(valuePattern, 'g');
  while ((match = valueRe.exec(scrubbed)) !== null) {
    refs.push({ specifier: match[1] ?? '', typeOnly: false });
  }
  const sideRe = new RegExp(sidePattern, 'g');
  while ((match = sideRe.exec(scrubbed)) !== null) {
    refs.push({ specifier: match[1] ?? '', typeOnly: false });
  }
  return refs;
}

function toSrcRel(full: string): string {
  return path.relative(SRC_ROOT, full).split(path.sep).join('/');
}

function featureOf(rel: string): string | null {
  const found = rel.match(/^features\/([^/]+)/);
  return found === null ? null : (found[1] ?? '');
}

function layerOf(rel: string): string | null {
  const found = rel.match(/^features\/[^/]+\/(api|hooks|validation|components)\//);
  return found === null ? null : (found[1] ?? '');
}

const VALUE_GUARDED: Readonly<Record<string, readonly string[]>> = {
  components: ['api', 'validation'],
  validation: ['api', 'hooks', 'components'],
  api: ['hooks', 'components', 'validation'],
};

function layerInFeature(target: string, feature: string): string | null {
  // eslint-disable-next-line security/detect-non-literal-regexp -- feature name is internal
  const found = target.match(new RegExp('^features/' + feature + '/(api|hooks|validation|components)/'));
  return found === null ? null : (found[1] ?? '');
}

function resolveRelative(source: string, specifier: string): string | null {
  if (!specifier.startsWith('.')) return null;
  const slash = source.lastIndexOf('/');
  const dir = slash < 0 ? '' : source.slice(0, slash);
  const joined = dir === '' ? specifier : dir + '/' + specifier;
  return path.posix.normalize(joined);
}

function isCompositionTarget(target: string): boolean {
  const head = target.split('/')[0] ?? '';
  if (COMPOSITION_DIRS.includes(head)) return true;
  return APP_FILES.includes(head);
}

function isDeepFeatureTarget(target: string): boolean {
  const parts = target.split('/');
  if (parts[0] !== 'features' || parts.length < 3) return false;
  const entry = parts[2] ?? '';
  return entry !== 'index' && entry !== 'index.ts' && entry !== 'index.tsx';
}

function layerReason(feature: string, source: string, target: string, typeOnly: boolean): string | null {
  const fromLayer = layerOf(source);
  const toLayer = target === '' ? null : layerInFeature(target, feature);
  if (fromLayer === null || toLayer === null || toLayer === fromLayer) return null;
  if (fromLayer === 'hooks') {
    return toLayer === 'components' ? 'hook ' + source + ' imports views; hooks stay headless' : null;
  }
  if (typeOnly) return null;
  const guarded = VALUE_GUARDED[fromLayer] ?? [];
  if (!guarded.includes(toLayer)) return null;
  return fromLayer + ' ' + source + ' value-imports ' + toLayer;
}

function featureReason(source: string, specifier: string, target: string | null, typeOnly: boolean): Violation | null {
  const feature = featureOf(source) ?? '';
  const direct = specifier.match(/features\/[^'"]+/);
  if (direct !== null) {
    const reason = 'feature ' + feature + ' reaches ' + direct[0] + '; use relative own-file imports';
    return { file: source, specifier, kind: 'cross-feature', reason };
  }
  if (target === null) return null;
  const sibling = featureOf(target);
  if (sibling !== null && sibling !== feature) {
    return { file: source, specifier, kind: 'cross-feature', reason: 'feature ' + feature + ' imports sibling ' + sibling };
  }
  if (isCompositionTarget(target)) {
    return { file: source, specifier, kind: 'composition-dep', reason: 'feature ' + feature + ' depends on composition ' + target };
  }
  const reason = layerReason(feature, source, target, typeOnly);
  return reason === null ? null : { file: source, specifier, kind: 'layer', reason };
}

function compositionReason(source: string, specifier: string, target: string | null): Violation | null {
  // eslint-disable-next-line security/detect-unsafe-regex -- static pattern over import specifiers
  const direct = specifier.match(/features\/([^/'"]+)(\/[^'"]*)?/);
  if (direct !== null && direct[2] !== undefined && direct[2] !== '/index') {
    const reason = 'composition ' + source + ' imports feature internals ' + direct[0];
    return { file: source, specifier, kind: 'deep', reason };
  }
  if (target !== null && featureOf(target) !== null && isDeepFeatureTarget(target)) {
    const reason = 'composition ' + source + ' imports feature internals ' + target;
    return { file: source, specifier, kind: 'deep', reason };
  }
  return null;
}

function classifyImport(source: string, ref: ImportRef): Violation | null {
  const target = resolveRelative(source, ref.specifier);
  if (featureOf(source) !== null) {
    return featureReason(source, ref.specifier, target, ref.typeOnly);
  }
  return compositionReason(source, ref.specifier, target);
}

function scanAll(): Violation[] {
  const violations: Violation[] = [];
  for (const full of collectSources(SRC_ROOT)) {
    const file = toSrcRel(full);
    // eslint-disable-next-line security/detect-non-literal-fs-filename -- scanner reads collected paths
    const content = fs.readFileSync(full, 'utf8');
    for (const ref of extractImports(content)) {
      const hit = classifyImport(file, ref);
      if (hit !== null) violations.push(hit);
    }
  }
  return violations;
}

function describeViolation(v: Violation): string {
  return v.file + ' -> ' + v.specifier + ' [' + v.kind + '] ' + v.reason;
}

const SYNTHETIC: readonly SyntheticCase[] = [
  { source: 'shell/RouteContent.tsx', specifier: '../features/announcements', typeOnly: false, allowed: true },
  { source: 'shell/RouteContent.tsx', specifier: '../features/announcements/components/AnnouncementsScreen', typeOnly: false, allowed: false },
  { source: 'shell/routes.ts', specifier: '../features/status/index', typeOnly: false, allowed: true },
  { source: 'navigation/MemberStatusTab.tsx', specifier: '../features/profile', typeOnly: false, allowed: true },
  { source: 'navigation/MemberStatusTab.tsx', specifier: '../features/profile/components/ProfileView', typeOnly: false, allowed: false },
  { source: 'features/status/components/StatusScreen.tsx', specifier: '../api/statusApi', typeOnly: false, allowed: false },
  { source: 'features/status/components/StatusScreen.tsx', specifier: '../api/statusApi', typeOnly: true, allowed: true },
  { source: 'features/announcements/hooks/useAnnouncementsFeed.ts', specifier: '../components/AnnouncementsView', typeOnly: false, allowed: false },
  { source: 'features/sign-in/components/SignInFields.tsx', specifier: '../../rotation/api/rotationApi', typeOnly: false, allowed: false },
  { source: 'features/status/components/StatusScreen.tsx', specifier: '../../../navigation/MemberNavigator', typeOnly: false, allowed: false },
  { source: 'features/rotation/api/rotationApi.ts', specifier: '../validation/rotationValidation', typeOnly: true, allowed: true },
  { source: 'features/rotation/api/rotationApi.ts', specifier: '../validation/rotationValidation', typeOnly: false, allowed: false },
  { source: 'features/onboarding/validation/fields.ts', specifier: '../api/model', typeOnly: true, allowed: true },
  { source: 'features/onboarding/validation/fields.ts', specifier: '../api/model', typeOnly: false, allowed: false },
  { source: 'features/contributions/hooks/useContributionForm.ts', specifier: '../api/contributionsApi', typeOnly: false, allowed: true },
  { source: 'features/status/components/StatusScreen.tsx', specifier: '../../../components/ui', typeOnly: false, allowed: true },
];

describe('mobile import boundaries (T106)', () => {
  it('composition imports every feature only through its barrel', () => {
    const deep = scanAll().filter((v) => v.kind === 'deep');
    expect(deep.map(describeViolation)).toEqual([]);
  });

  it('profile is consumed only through its barrel', () => {
    const profile = scanAll().filter((v) => v.kind === 'deep' && v.specifier.includes('profile'));
    expect(profile.map(describeViolation)).toEqual([]);
  });

  it('no feature imports another feature', () => {
    const cross = scanAll().filter((v) => v.kind === 'cross-feature');
    expect(cross.map(describeViolation)).toEqual([]);
  });

  it('no feature imports composition', () => {
    const deps = scanAll().filter((v) => v.kind === 'composition-dep');
    expect(deps.map(describeViolation)).toEqual([]);
  });

  it('one-way layer flow holds (views -> hooks -> api/validation)', () => {
    const layers = scanAll().filter((v) => v.kind === 'layer');
    expect(layers.map(describeViolation)).toEqual([]);
  });

  it('flags synthetic violations while passing legal imports (red-first proof)', () => {
    for (const item of SYNTHETIC) {
      const hit = classifyImport(item.source, { specifier: item.specifier, typeOnly: item.typeOnly });
      if (item.allowed) {
        expect(hit).toBeNull();
      } else {
        expect(hit).not.toBeNull();
      }
    }
  });
});
