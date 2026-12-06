import { IconBase, type IconProps } from './IconBase';

/**
 * Emblem-replacement icons (T022, FR-003).
 *
 * Each component replaces an ad-hoc symbol character that was used as
 * an icon in production code (see the approved Web Icon Catalog, T021).
 * Brand and clear glyphs reuse established stroke geometry; paging glyphs
 * use feather-style single and double chevrons. Paging, clear, and revoke
 * sites convey meaning through the glyph alone, so those components
 * render meaningful by contract and require a label.
 */

export function BrandCrossIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={24}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M12 3v18" /><path d="M6 9h12" /></>
    </IconBase>
  );
}

export function ClearIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2.5}
      defaultSize={13}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><line x1="18" y1="6" x2="6" y2="18" /><line x1="6" y1="6" x2="18" y2="18" /></>
    </IconBase>
  );
}

export function PagingFirstIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><polyline points="11 17 6 12 11 7" /><polyline points="18 17 13 12 18 7" /></>
    </IconBase>
  );
}

export function PagingPrevIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <polyline points="15 18 9 12 15 6" />
    </IconBase>
  );
}

export function PagingNextIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <polyline points="9 18 15 12 9 6" />
    </IconBase>
  );
}

export function PagingLastIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><polyline points="13 17 18 12 13 7" /><polyline points="6 17 11 12 6 7" /></>
    </IconBase>
  );
}

/**
 * String serialization of the shared check and clear glyphs for
 * non-React hosts. SweetAlert toasts take HTML strings, so `swal.ts`
 * renders through this helper instead of holding raw vector data.
 * Inner markup matches `CheckIcon` and `ClearIcon` above.
 */
export function toastGlyphSvg(kind: 'check' | 'clear'): string {
  const inner =
    kind === 'check'
      ? '<polyline points="20 6 9 17 4 12"/>'
      : '<line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/>';
  return `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">${inner}</svg>`;
}
