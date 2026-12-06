import { View } from 'react-native';

interface IconBaseProps {
  size?: number;
  color?: string;
  decorative: boolean;
  accessibleLabel: string;
  testID?: string;
}

const DEFAULT_SIZE = 24;
const DEFAULT_COLOR = '#666666';

/**
 * Shared placeholder body for the scaffold icons.
 * T023 replaces each body with real vector rendering.
 * The accessibility contract here is final and does not change:
 * meaningful icons expose role "image" plus a label,
 * decorative icons hide from assistive technology.
 */
export function IconBase({
  size = DEFAULT_SIZE,
  color = DEFAULT_COLOR,
  decorative,
  accessibleLabel,
  testID,
}: IconBaseProps) {
  const style = {
    width: size,
    height: size,
    borderRadius: size / 4,
    borderWidth: 1,
    borderColor: color,
  };

  if (decorative) {
    return (
      <View
        accessible={false}
        accessibilityElementsHidden={true}
        importantForAccessibility="no-hide-descendants"
        testID={testID}
        style={style}
      />
    );
  }

  return (
    <View
      accessible={true}
      accessibilityRole="image"
      accessibilityLabel={accessibleLabel}
      testID={testID}
      style={style}
    />
  );
}
