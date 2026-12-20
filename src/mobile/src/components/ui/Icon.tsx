import type { ReactElement } from 'react';

import {
  AlertIcon,
  AlertTriangleIcon,
  BellIcon,
  CheckCircleIcon,
  CheckIcon,
  ChurchIcon,
  EyeIcon,
  EyeOffIcon,
  LockIcon,
  UserIcon,
  type IconProps as GlyphProps,
} from '../icons';

export type IconName =
  | 'alert'
  | 'alert-triangle'
  | 'bell'
  | 'check'
  | 'check-circle'
  | 'church'
  | 'eye'
  | 'eye-off'
  | 'lock'
  | 'user';

export interface IconProps extends GlyphProps {
  /** Glyph to render from the shared icon set. */
  readonly name: IconName;
}

const CATALOG: Record<IconName, (props: GlyphProps) => ReactElement> = {
  alert: AlertIcon,
  'alert-triangle': AlertTriangleIcon,
  bell: BellIcon,
  check: CheckIcon,
  'check-circle': CheckCircleIcon,
  church: ChurchIcon,
  eye: EyeIcon,
  'eye-off': EyeOffIcon,
  lock: LockIcon,
  user: UserIcon,
};

/**
 * Single entry point for the shared icon set with a predictable `name` prop.
 * An icon is decorative unless the caller supplies an accessible label or
 * explicitly sets `decorative`. Size and color pass through to the glyph.
 */
export function Icon({ name, decorative, ...props }: IconProps) {
  const Glyph = CATALOG[name];
  const isDecorative = decorative ?? props.accessibleLabel === undefined;
  return <Glyph {...props} decorative={isDecorative} />;
}
