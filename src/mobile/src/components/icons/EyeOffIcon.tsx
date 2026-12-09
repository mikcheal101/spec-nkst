import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Hide password';
const DEFAULT_TEST_ID = 'icon-eye-off';

/**
 * 24x24 outline paths: partial eye contours, pupil arc, slash.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const EYE_OFF_PATHS: readonly string[] = [
  'M17.94 17.94A10.07 10.07 0 0 1 12 20c-7 0-11-8-11-8a18.45 18.45 0 0 1 5.06-5.94',
  'M9.9 4.24A9.12 9.12 0 0 1 12 4c7 0 11 8 11 8a18.5 18.5 0 0 1-2.16 3.19',
  'M14.12 14.12a3 3 0 1 1-4.24-4.24',
  'M1 1l22 22',
];

/**
 * EyeOffIcon toggles password visibility back to masked (auth fields).
 * Meaningful icon: it announces the "hide password" action.
 * Same props contract as every icon in this module.
 */
export function EyeOffIcon({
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
      paths={EYE_OFF_PATHS}
    />
  );
}
