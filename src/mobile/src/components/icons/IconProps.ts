/**
 * Shared props for every typed icon in this module.
 *
 * R-02 requires props for size and for decorative-vs-meaningful marking.
 * A meaningful icon exposes an accessible label. A decorative icon hides
 * from assistive technology. The props stay identical when the T023
 * vector migration replaces each placeholder body, so call-site code
 * does not change.
 */
export interface IconProps {
  /** Icon box edge length in points. Default: 24. */
  size?: number;
  /** Placeholder outline color. Vector icons use this as stroke color. */
  color?: string;
  /**
   * True when the icon conveys no independent meaning.
   * Decorative icons render with accessible={false}.
   * Default: false (meaningful).
   */
  decorative?: boolean;
  /**
   * Accessible label for a meaningful icon.
   * When omitted, the component uses its catalog default label.
   * Ignored when decorative is true.
   */
  accessibleLabel?: string;
  /** Stable test identifier. Each icon supplies a default value. */
  testID?: string;
}
