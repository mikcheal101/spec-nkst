import { IconBase, type IconProps } from './IconBase';

/**
 * Control icons. Vector data copies the two inline SVGs in the language
 * control of `src/web/src/components/Layout.tsx` verbatim (globe at
 * size 16, chevron at size 12, both with stroke width 2).
 */

export function GlobeIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={16}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <>
        <circle cx="12" cy="12" r="10" />
        <line x1="2" y1="12" x2="22" y2="12" />
        <path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z" />
      </>
    </IconBase>
  );
}

export function ChevronDownIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={12}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <polyline points="6 9 12 15 18 9" />
    </IconBase>
  );
}
