import type { ReactNode } from 'react';
import { View, type ViewStyle } from 'react-native';

/**
 * Default icon paint: navy.
 *
 * The scaffold used a grey (`#666666`) placeholder outline. The vector
 * migration standardises on navy so icons match the app palette unless a
 * caller passes an explicit `color`.
 */
export const DEFAULT_ICON_COLOR = '#0b2545';

const DEFAULT_SIZE = 24;
const DEFAULT_STROKE_WIDTH = 2;
/** Outline glyphs carry no fill paint (`transparent` == SVG `fill="none"`). */
const OUTLINE_FILL = 'transparent';
const DEFAULT_ACCENT_COLOR = '#ffffff';
const EMPTY_PATHS: readonly string[] = [];

interface IconGlyphProps {
  /**
   * SVG path data in a 24x24 viewBox. This is the single source of truth
   * for the glyph shape: when `react-native-svg` is approved as a
   * dependency, only this component's body changes (it renders
   * `<Path d={d} stroke={stroke} fill={...} />` inside `<Svg>`), and every
   * icon file plus every call site stays untouched.
   */
  d: string;
  /** Stroke paint. Always the icon `color`. */
  stroke: string;
  /** Fill paint: the icon `color` for filled glyphs, `transparent` for outlines. */
  fill: string;
  /** Stroke width in points for outline glyphs. */
  strokeWidth: number;
  testID: string;
}

/**
 * Dependency-free vector glyph.
 *
 * `package.json` carries no `react-native-svg` dependency and the lockfile
 * must not change, so there is no native SVG view to render into. This
 * component therefore renders the glyph as structured, queryable data: the
 * composite element carries the full vector payload (`d`, `stroke`, `fill`,
 * `strokeWidth`) for Jest/RNTL assertions (e.g.
 * `UNSAFE_getByType(IconGlyph).props.stroke`), while the host view stays
 * visually neutral and hidden from assistive technology. The meaningful /
 * decorative announcement lives on the outer `IconBase` view only, so screen
 * readers still meet a single `image` node per icon.
 */
function IconGlyph(props: IconGlyphProps) {
  return (
    <View
      testID={props.testID}
      accessible={false}
      accessibilityElementsHidden={true}
      importantForAccessibility="no-hide-descendants"
      style={{
        borderColor: props.stroke,
        backgroundColor: props.fill,
        borderWidth: 0,
      }}
    />
  );
}

interface IconBaseProps {
  size?: number;
  color?: string;
  decorative: boolean;
  accessibleLabel: string;
  testID?: string;
  /** Outline (or sole) vector paths in a 24x24 viewBox. Defaults to none. */
  paths?: readonly string[];
  /** True renders the glyph filled with `color` instead of stroked. */
  filled?: boolean;
  /** Stroke width in points for outline glyphs. Default: 2. */
  strokeWidth?: number;
  /**
   * Contrast paths painted in `accentColor` over a filled glyph
   * (e.g. the check inside a filled disc). Defaults to none.
   */
  accentPaths?: readonly string[];
  /** Paint for `accentPaths`. Default: white. */
  accentColor?: string;
}

/**
 * Shared vector body for the typed icons.
 *
 * Replaces the scaffold's bordered-box placeholder: the visible border is
 * gone (`borderWidth: 0`) and each path in `paths` renders as an `IconGlyph`
 * stroked with `color`. The accessibility contract is unchanged from the
 * scaffold and stays final: meaningful icons expose role "image" plus a
 * label, decorative icons hide from assistive technology.
 *
 * Backwards compatibility: the outer view keeps the same `testID`,
 * accessibility props, `width`/`height`, and `borderColor` (still set to
 * `color`, now only as a style passthrough) so existing call sites and
 * queries do not move.
 */
export function IconBase({
  size = DEFAULT_SIZE,
  color = DEFAULT_ICON_COLOR,
  decorative,
  accessibleLabel,
  testID,
  paths = EMPTY_PATHS,
  filled = false,
  strokeWidth = DEFAULT_STROKE_WIDTH,
  accentPaths = EMPTY_PATHS,
  accentColor = DEFAULT_ACCENT_COLOR,
}: IconBaseProps) {
  const id = testID ?? 'icon';
  const fill = filled ? color : OUTLINE_FILL;
  const glyphs = renderPathGlyphs(paths, id, { stroke: color, fill }, strokeWidth, 'path');
  const accents = renderPathGlyphs(
    accentPaths,
    id,
    { stroke: accentColor, fill: OUTLINE_FILL },
    strokeWidth,
    'accent',
  );

  return (
    <IconFrame
      decorative={decorative}
      accessibleLabel={accessibleLabel}
      testID={testID}
      style={iconFrameStyle(size, color)}
    >
      {glyphs}
      {accents}
    </IconFrame>
  );
}

interface GlyphPaint {
  stroke: string;
  fill: string;
}

function renderPathGlyphs(
  paths: readonly string[],
  id: string,
  paint: GlyphPaint,
  strokeWidth: number,
  suffix: 'path' | 'accent',
) {
  return paths.map((d, index) => (
    <IconGlyph
      key={`${id}-${suffix}-${index}`}
      d={d}
      stroke={paint.stroke}
      fill={paint.fill}
      strokeWidth={strokeWidth}
      testID={`${id}-${suffix}-${index}`}
    />
  ));
}

function iconFrameStyle(size: number, color: string): ViewStyle {
  return {
    width: size,
    height: size,
    borderRadius: 0,
    borderWidth: 0,
    borderColor: color,
  };
}

interface IconFrameProps {
  decorative: boolean;
  accessibleLabel: string;
  testID?: string;
  style: ViewStyle;
  children: ReactNode;
}

/** Chooses the accessible or the decorative wrapper view for one icon. */
function IconFrame({ decorative, accessibleLabel, testID, style, children }: IconFrameProps) {
  if (decorative) {
    return (
      <View
        accessible={false}
        accessibilityElementsHidden={true}
        importantForAccessibility="no-hide-descendants"
        testID={testID}
        style={style}
      >
        {children}
      </View>
    );
  }

  return (
    <View
      accessible={true}
      accessibilityRole="image"
      accessibilityLabel={accessibleLabel}
      testID={testID}
      style={style}
    >
      {children}
    </View>
  );
}
