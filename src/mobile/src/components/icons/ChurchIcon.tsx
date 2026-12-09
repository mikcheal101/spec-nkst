import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Church';
const DEFAULT_TEST_ID = 'icon-church';

/**
 * 24x24 outline paths: steeple cross, nave body, door.
 * Stroke: `color`. Rendered by `IconBase`.
 */
export const CHURCH_PATHS: readonly string[] = [
  'M12 1v3M10 2h4',
  'M4 21V10l8-6 8 6v11',
  'M10 21v-4a2 2 0 0 1 4 0v4',
];

/**
 * ChurchIcon marks a church option in the church list.
 * FR-002 source list. Meaningful icon.
 */
export function ChurchIcon({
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
      paths={CHURCH_PATHS}
    />
  );
}
