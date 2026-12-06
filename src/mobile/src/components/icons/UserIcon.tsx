import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Username';
const DEFAULT_TEST_ID = 'icon-user';

/**
 * UserIcon marks the username field.
 * FR-003 source list. Meaningful icon. Final glyph lands in T023.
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
    />
  );
}
