import type { ReactNode } from 'react';

/**
 * Props for every typed icon in this module.
 *
 * Decorative icons render with `aria-hidden` and need no label.
 * Meaningful icons require `decorative={false}` plus a `label`.
 * The type system enforces the label for meaningful use.
 */
export type IconProps =
  | { size?: number; className?: string; decorative?: true; label?: never; filled?: boolean }
  | { size?: number; className?: string; decorative: false; label: string; filled?: boolean };

interface IconBaseOptions {
  size: number | undefined;
  className: string | undefined;
  strokeWidth: number;
  defaultSize: number;
  decorative: boolean;
  filled?: boolean | undefined;
  label: string | undefined;
  children: ReactNode;
}

/**
 * Shared SVG shell. It applies the source-group stroke width and size
 * defaults and the decorative-vs-meaningful marking. Icon components
 * supply only their verbatim vector children.
 */
export function IconBase({
  size,
  className,
  strokeWidth,
  defaultSize,
  decorative,
  filled,
  label,
  children,
}: IconBaseOptions) {
  const dimension = size ?? defaultSize;
  if (!decorative) {
    return (
      <svg
        viewBox="0 0 24 24"
        width={dimension}
        height={dimension}
        fill={filled ? 'currentColor' : 'none'}
        stroke={filled ? 'none' : 'currentColor'}
        strokeWidth={strokeWidth}
        strokeLinecap="round"
        strokeLinejoin="round"
        className={className}
        role="img"
        aria-label={label}
      >
        {children}
      </svg>
    );
  }
  return (
    <svg
      viewBox="0 0 24 24"
      width={dimension}
      height={dimension}
      fill={filled ? 'currentColor' : 'none'}
      stroke={filled ? 'none' : 'currentColor'}
      strokeWidth={strokeWidth}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
    >
      {children}
    </svg>
  );
}
