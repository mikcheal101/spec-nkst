import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Username';
const DEFAULT_TEST_ID = 'icon-user';

/**
 * 24x24 outline paths: shoulders, head circle.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const USER_PATHS: readonly string[] = [
  'M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2',
  'M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z',
];

/**
 * UserIcon marks the username field.
 * FR-003 source list. Meaningful icon.
 */
export function UserIcon({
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
      paths={USER_PATHS}
    />
  );
}
