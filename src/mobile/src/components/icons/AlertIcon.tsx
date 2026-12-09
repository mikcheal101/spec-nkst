import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Error';
const DEFAULT_TEST_ID = 'icon-alert';

const ALERT_TRIANGLE_LABEL = 'Warning';
const ALERT_TRIANGLE_TEST_ID = 'icon-alert-triangle';

/**
 * 24x24 outline paths: warning triangle, exclamation bar, exclamation dot.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const ALERT_PATHS: readonly string[] = [
  'M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z',
  'M12 9v4',
  'M12 17h.01',
];

/** 24x24 filled triangle silhouette for the triangle variant. Fill: `color`. */
export const ALERT_TRIANGLE_PATHS: readonly string[] = ['M12 2L1 21h22z'];

/** Contrast exclamation painted over the filled triangle. Stroke: white by default. */
export const ALERT_TRIANGLE_ACCENT_PATHS: readonly string[] = ['M12 8v5', 'M12 16.5h.01'];

/**
 * AlertIcon signals an error message.
 * FR-003 source list. Meaningful icon.
 */
export function AlertIcon({
  size,
  color,
  decorative = false,
  accessibleLabel = DEFAULT_LABEL,
  testID = DEFAULT_TEST_ID,
}: IconProps) {
  return (
    <IconBase
      size={size}
      color={color}
      decorative={decorative}
      accessibleLabel={accessibleLabel}
      testID={testID}
      paths={ALERT_PATHS}
    />
  );
}

/**
 * AlertTriangleIcon is the filled alert-triangle badge for toast surfaces
 * (006 toasts): a triangle filled with `color` carrying a contrast
 * exclamation mark. Meaningful icon. Same props contract as every icon in
 * this module.
 */
export function AlertTriangleIcon({
  size,
  color,
  decorative = false,
  accessibleLabel = ALERT_TRIANGLE_LABEL,
  testID = ALERT_TRIANGLE_TEST_ID,
}: IconProps) {
  return (
    <IconBase
      size={size}
      color={color}
      decorative={decorative}
      accessibleLabel={accessibleLabel}
      testID={testID}
      paths={ALERT_TRIANGLE_PATHS}
      filled
      accentPaths={ALERT_TRIANGLE_ACCENT_PATHS}
    />
  );
}
