import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_TEST_ID = 'icon-lock';

/**
 * 24x24 outline paths: shackle, body.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const LOCK_PATHS: readonly string[] = ['M8 11V7a4 4 0 0 1 8 0v4', 'M4 11h16v9H4z'];

/**
 * LockIcon adorns the password field.
 * FR-003 source list. Decorative icon: the field already has a label,
 * so the icon conveys no independent meaning and stays hidden
 * from assistive technology.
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
      paths={LOCK_PATHS}
    />
  );
}
