import { IconBase, type IconProps } from './IconBase';

/**
 * Feature-grid icons. Each `d` string copies the `features` array from
 * `src/web/src/components/AuthLayout.tsx` verbatim. Presentation defaults
 * (stroke width 1.6, size 22) also copy the AuthLayout source.
 *
 * These vectors differ from the navigation set even where the meaning
 * overlaps. Each component maps to exactly one future Icon Catalog Entry.
 * The specification owner approves any later merge of duplicates.
 */

export function FeatureMembersIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75" />
    </IconBase>
  );
}

export function FeatureChurchesIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M3 21h18M5 21V7l7-4 7 4v14M9 21v-6h6v6M10 9h.01M14 9h.01" />
    </IconBase>
  );
}

export function FeatureContributionsIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M2 7h20v10H2zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 12h.01M18 12h.01" />
    </IconBase>
  );
}

export function FeatureProjectsIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M8 2v4M16 2v4M3 10h18M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z" />
    </IconBase>
  );
}

export function FeatureAnnouncementsIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M3 11v2a1 1 0 0 0 1 1h2l4 4V6L6 10H4a1 1 0 0 0-1 1zM15 8a5 5 0 0 1 0 8M18 5a9 9 0 0 1 0 14" />
    </IconBase>
  );
}

export function FeatureAdminsIcon(props: IconProps) {
  return (
    <IconBase
      size={props.size}
      className={props.className}
      strokeWidth={1.6}
      defaultSize={22}
      decorative={props.decorative ?? true}
      label={props.label}
    >
      <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10zM9 12l2 2 4-4" />
    </IconBase>
  );
}
