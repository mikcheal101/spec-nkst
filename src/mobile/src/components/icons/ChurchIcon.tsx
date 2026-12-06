import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Church';
const DEFAULT_TEST_ID = 'icon-church';

/**
 * ChurchIcon marks a church option in the church list.
 * FR-002 source list. Meaningful icon. Vector data lands in T023.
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
    />
  );
}
