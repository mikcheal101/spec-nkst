import type { ComponentType } from 'react'
import {
  CheckIcon,
  ChevronDownIcon,
  ChevronRightIcon,
  ClearIcon,
  PlusIcon,
  SearchIcon,
  type IconProps as CatalogIconProps,
} from '../icons'

/**
 * Shared icon primitive.
 *
 * The vector catalog lives in `src/components/icons`. This entry point does
 * not duplicate glyph geometry: it gives feature code one closed name set and
 * one accessible contract. Icons are decorative by default. A `label` makes
 * the icon meaningful for assistive technology.
 */
type IconName = 'check' | 'chevron-down' | 'chevron-right' | 'close' | 'plus' | 'search'

const GLYPHS: Record<IconName, ComponentType<CatalogIconProps>> = {
  check: CheckIcon,
  'chevron-down': ChevronDownIcon,
  'chevron-right': ChevronRightIcon,
  close: ClearIcon,
  plus: PlusIcon,
  search: SearchIcon,
}

export interface IconProps {
  /** Closed glyph name. Raw symbol or emoji text is never accepted. */
  name: IconName
  /** Square size in pixels. Defaults to 16. */
  size?: number
  /** Accessible name. Omit for decorative icons. */
  label?: string
  className?: string
}

export function Icon({ name, size = 16, label, className }: IconProps) {
  const Glyph = GLYPHS[name]
  if (label) return <Glyph size={size} className={className} decorative={false} label={label} />
  return <Glyph size={size} className={className} decorative />
}
