import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_TEST_ID = 'icon-lock';

/**
 * LockIcon adorns the password field.
 * FR-003 source list. Decorative icon: the field already has a label,
 * so the icon conveys no independent meaning and stays hidden
 * from assistive technology. Final glyph lands in T023.
 */
export function LockIcon({
  size,
  color,
  decorative = true,
  accessibleLabel = '',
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
