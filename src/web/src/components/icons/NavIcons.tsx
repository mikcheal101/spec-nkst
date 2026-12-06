import { IconBase, type IconProps } from './IconBase';

/**
 * Navigation icons. Vector data copies `iconPaths` from
 * `src/web/src/components/Layout.tsx` verbatim. Presentation defaults
 * (stroke width 1.8, size 18) also copy the `NavIcon` source.
 */

export function DashboardIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></>
    </IconBase>
  );
}

export function ChurchIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M12 2v5" /><path d="M9.5 4.5h5" /><path d="M4 22V11l8-5 8 5v11" /><path d="M9 22v-5h6v5" /></>
    </IconBase>
  );
}

export function CrossIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M12 3v18" /><path d="M6 9h12" /></>
    </IconBase>
  );
}

export function UserIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2" /><circle cx="12" cy="7" r="4" /></>
    </IconBase>
  );
}

export function HandshakeIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M8 13l2.5 2.5a2 2 0 0 0 2.8 0L17 12" /><path d="M2 12l4-4 4 2 4-2 4 4" /><path d="M6 16l3 3 3-3" /><path d="M13 19l3-3" /></>
    </IconBase>
  );
}

export function UsersIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M22 21v-2a4 4 0 0 0-3-3.87" /><path d="M16 3.13a4 4 0 0 1 0 7.75" /></>
    </IconBase>
  );
}

export function ShieldIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      filled={props.filled}
      label={props.label}
    >
      <><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" /></>
    </IconBase>
  );
}

export function ClipboardIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><rect x="8" y="2" width="8" height="4" rx="1" /><path d="M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h2" /></>
    </IconBase>
  );
}

export function BanknoteIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><rect x="2" y="6" width="20" height="12" rx="2" /><circle cx="12" cy="12" r="2" /><path d="M6 12h.01M18 12h.01" /></>
    </IconBase>
  );
}

export function MegaphoneIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="m3 11 18-5v12L3 14v-3z" /><path d="M11.6 16.8a3 3 0 1 1-5.8-1.6" /></>
    </IconBase>
  );
}

export function BellIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" /><path d="M13.73 21a2 2 0 0 1-3.46 0" /></>
    </IconBase>
  );
}

export function SettingsIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z" /></>
    </IconBase>
  );
}

export function LogoutIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" /><polyline points="16 17 21 12 16 7" /><line x1="21" y1="12" x2="9" y2="12" /></>
    </IconBase>
  );
}

export function SearchIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.8}
      defaultSize={18}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <><circle cx="11" cy="11" r="8" /><line x1="21" y1="21" x2="16.65" y2="16.65" /></>
    </IconBase>
  );
}
