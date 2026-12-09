import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Confirmed';
const DEFAULT_TEST_ID = 'icon-check';

const CHECK_CIRCLE_LABEL = 'Success';
const CHECK_CIRCLE_TEST_ID = 'icon-check-circle';

/**
 * 24x24 outline path: check mark.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const CHECK_PATHS: readonly string[] = ['M20 6L9 17l-5-5'];

/** 24x24 filled disc for the circle variant. Fill: `color`. */
export const CHECK_CIRCLE_PATHS: readonly string[] = ['M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z'];

/** Contrast check painted over the filled disc. Stroke: white by default. */
export const CHECK_CIRCLE_ACCENT_PATHS: readonly string[] = ['M8 12.5l2.7 2.7L16.5 9'];

/**
 * CheckIcon marks a confirmed or selected state.
 * FR-002 source list. Meaningful icon.
 */
export function CheckIcon({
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
      paths={CHECK_PATHS}
    />
  );
}

/**
 * CheckCircleIcon is the filled check-circle badge for toast surfaces
 * (006 toasts): a disc filled with `color` carrying a contrast check mark.
 * Meaningful icon. Same props contract as every icon in this module.
 */
export function CheckCircleIcon({
  size,
  color,
  decorative = false,
  accessibleLabel = CHECK_CIRCLE_LABEL,
  testID = CHECK_CIRCLE_TEST_ID,
}: IconProps) {
  return (
    <IconBase
      size={size}
      color={color}
      decorative={decorative}
      accessibleLabel={accessibleLabel}
      testID={testID}
      paths={CHECK_CIRCLE_PATHS}
      filled
      accentPaths={CHECK_CIRCLE_ACCENT_PATHS}
    />
  );
}
