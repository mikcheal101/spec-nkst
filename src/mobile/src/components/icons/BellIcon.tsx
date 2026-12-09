import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Notifications';
const DEFAULT_TEST_ID = 'icon-bell';

/**
 * 24x24 outline paths: bell body, clapper.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const BELL_PATHS: readonly string[] = [
  'M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9',
  'M13.73 21a2 2 0 0 1-3.46 0',
];

/**
 * BellIcon marks the notifications entry point.
 * Meaningful icon: it labels the control that opens notifications.
 * Same props contract as every icon in this module.
 */
export function BellIcon({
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
      paths={BELL_PATHS}
    />
  );
}
