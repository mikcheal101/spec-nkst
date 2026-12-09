import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Show password';
const DEFAULT_TEST_ID = 'icon-eye';

/**
 * 24x24 outline paths: eye outline, pupil.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const EYE_PATHS: readonly string[] = [
  'M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z',
  'M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0z',
];

/**
 * EyeIcon toggles password visibility to plain text (auth fields).
 * Meaningful icon: it announces the "show password" action.
 * Same props contract as every icon in this module.
 */
export function EyeIcon({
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
      paths={EYE_PATHS}
    />
  );
}
