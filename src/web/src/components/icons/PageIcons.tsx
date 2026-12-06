import { IconBase, type IconProps } from './IconBase';

/**
 * Page-level action and contact icons (T022).
 *
 * Each vector below copies one page-level inline SVG verbatim from
 * `src/web/src/pages/` (see the approved Web Icon Catalog, T021).
 * Presentation defaults (stroke width, default size) copy the dominant
 * call-site source per icon. Call sites pass `size` where the original
 * width differs. Decorative by default (`aria-hidden`); icon-only
 * controls pass `decorative={false}` plus a label.
 *
 * Near-match unifications owned by the specification owner (approve-all):
 * - H5/M23 group variant sites use seeded `UsersIcon`, not a new entry (R1).
 * - H8/M20 single-person variant sites use seeded `UserIcon` (R2).
 * - The Announcements pencil variant unifies into `EditIcon` below.
 * - The single-path plus encoding (`M12 2v20M2 12h20`) unifies into
 *   `PlusIcon` below.
 * Trash sites without inner vertical lines (Settings) unify into the
 * majority `TrashIcon` vector below, which carries the inner lines.
 */

export function PlusIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2.5}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><line x1="12" y1="5" x2="12" y2="19" /><line x1="5" y1="12" x2="19" y2="12" /></>
    </IconBase>
  );
}

export function XIcon(props: IconProps) {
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

export function CheckIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2.5}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <polyline points="20 6 9 17 4 12" />
    </IconBase>
  );
}

export function EyeIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={15}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z" /><circle cx="12" cy="12" r="3" /></>
    </IconBase>
  );
}

export function EditIcon(props: IconProps) {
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
      <><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7" /><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z" /></>
    </IconBase>
  );
}

export function TrashIcon(props: IconProps) {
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
      <><polyline points="3 6 5 6 21 6" /><path d="M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2" /><line x1="10" y1="11" x2="10" y2="17" /><line x1="14" y1="11" x2="14" y2="17" /></>
    </IconBase>
  );
}

export function ArrowLeftIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2.5}
      defaultSize={14}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><line x1="19" y1="12" x2="5" y2="12" /><polyline points="12 19 5 12 12 5" /></>
    </IconBase>
  );
}

export function ChevronRightIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2.5}
      defaultSize={16}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <polyline points="9 18 15 12 9 6" />
    </IconBase>
  );
}

export function UserPlusIcon(props: IconProps) {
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
      <><path d="M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="8.5" cy="7" r="4" /><line x1="20" y1="8" x2="20" y2="14" /><line x1="23" y1="11" x2="17" y2="11" /></>
    </IconBase>
  );
}

export function MailIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={13}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z" /><polyline points="22,6 12,13 2,6" /></>
    </IconBase>
  );
}

export function PhoneIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={13}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z" />
    </IconBase>
  );
}

export function MapPinIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={13}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z" /><circle cx="12" cy="10" r="3" /></>
    </IconBase>
  );
}

export function StarIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={8}
      decorative={props.decorative ?? true}
      filled
      label={props.label}
    >
      <path d="M12 2l3.09 6.26L22 9.27l-5 4.87L18.18 22 12 18.27 5.82 22 7 14.14l-5-4.87 6.91-1.01z" />
    </IconBase>
  );
}

export function FacebookBrandIcon(props: IconProps) {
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
      <path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z" />
    </IconBase>
  );
}

export function DocumentIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={16}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><polyline points="14 2 14 8 20 8" /><line x1="16" y1="13" x2="8" y2="13" /><line x1="16" y1="17" x2="8" y2="17" /></>
    </IconBase>
  );
}

export function LockIcon(props: IconProps) {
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
      <><rect x="3" y="11" width="18" height="11" rx="2" ry="2" /><path d="M7 11V7a5 5 0 0 1 10 0v4" /></>
    </IconBase>
  );
}

export function DownloadIcon(props: IconProps) {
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
      <><line x1="12" y1="5" x2="12" y2="19" /><polyline points="19 12 12 19 5 12" /></>
    </IconBase>
  );
}

/**
 * Explicit-arc gear variant (R3).
 *
 * Vector copies `src/web/src/pages/Settings.tsx` line 125 verbatim.
 * Geometric comparison against seeded `SettingsIcon` shows only
 * sub-decimal rounding drift (max 0.125 viewBox units, subpixel at
 * rendered sizes), but the encoding is not token-identical, so this
 * variant preserves the site rendering exactly. The owner may collapse
 * it into `SettingsIcon` after visual side-by-side confirmation.
 */
export function SettingsIconVariant(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={2}
      defaultSize={16}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z" /></>
    </IconBase>
  );
}
