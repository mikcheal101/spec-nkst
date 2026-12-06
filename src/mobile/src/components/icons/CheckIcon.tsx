import { IconBase } from './IconBase';
import type { IconProps } from './IconProps';

const DEFAULT_LABEL = 'Confirmed';
const DEFAULT_TEST_ID = 'icon-check';

/**
 * CheckIcon marks a confirmed or selected state.
 * FR-002 source list. Meaningful icon. Vector data lands in T023.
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
    />
  );
}
