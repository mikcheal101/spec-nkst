import type { ComponentType } from 'react'
import { SETTINGS_ROUTE_PERMISSIONS } from '../pages/settings/settingsAccess'
import {
  DashboardIcon,
  ChurchIcon,
  CrossIcon,
  UserIcon,
  HandshakeIcon,
  UsersIcon,
  ShieldIcon,
  ClipboardIcon,
  BanknoteIcon,
  MegaphoneIcon,
  BellIcon,
  SettingsIcon,
  LogoutIcon,
  SearchIcon,
  GlobeIcon,
  ChevronDownIcon,
  BrandCrossIcon,
  type IconProps,
} from './icons'

export const languages = [
  { code: 'en', label: 'English' },
  { code: 'es', label: 'Español' },
  { code: 'fr', label: 'Français' },
  { code: 'ha', label: 'Hausa' },
  { code: 'ig', label: 'Igbo' },
  { code: 'tiv', label: 'Tiv' },
  { code: 'yo', label: 'Yorùbá' },
]
const navIconMap = {
  dashboard: DashboardIcon,
  church: ChurchIcon,
  cross: CrossIcon,
  user: UserIcon,
  handshake: HandshakeIcon,
  users: UsersIcon,
  shield: ShieldIcon,
  clipboard: ClipboardIcon,
  banknote: BanknoteIcon,
  megaphone: MegaphoneIcon,
  bell: BellIcon,
  settings: SettingsIcon,
  logout: LogoutIcon,
  search: SearchIcon,
} as const satisfies Record<string, ComponentType<IconProps>>
export type IconName = keyof typeof navIconMap
export function NavIcon({ name, size = 18 }: { name: IconName; size?: number }) {
  const TypedIcon = navIconMap[name]
  return <TypedIcon size={size} />
}
export { GlobeIcon, ChevronDownIcon, BrandCrossIcon }
export interface NavItem {
  to: string
  icon: IconName
  labelKey: string
  permission?: string | string[]
}
const leadershipNavItems: NavItem[] = [
  { to: '/pastors', icon: 'cross', labelKey: 'nav.pastors', permission: 'can_read_pastor' },
  { to: '/elders', icon: 'user', labelKey: 'nav.elders', permission: 'can_read_elders' },
  { to: '/deacons', icon: 'handshake', labelKey: 'nav.deacons', permission: 'can_read_deacons' },
]
export const navItems: NavItem[] = [
  { to: '/dashboard', icon: 'dashboard', labelKey: 'nav.dashboard' },
  { to: '/churches', icon: 'church', labelKey: 'nav.churches', permission: 'can_read_church' },
  ...leadershipNavItems,
  // Matches the /members list route (App.tsx): GET /members is MEMBERS:VIEW.
  { to: '/members', icon: 'users', labelKey: 'nav.members', permission: ['can_view_members', 'MEMBERS:VIEW'] },
  { to: '/projects', icon: 'clipboard', labelKey: 'nav.projects', permission: 'can_read_projects' },
  { to: '/contributions', icon: 'banknote', labelKey: 'nav.contributions', permission: 'can_read_contribution' },
  { to: '/announcements', icon: 'megaphone', labelKey: 'nav.announcements', permission: 'can_read_announcements' },
  { to: '/notifications', icon: 'bell', labelKey: 'nav.notifications', permission: 'can_read_notification' },
  // Matches the /settings route (App.tsx) and its tab authority model.
  { to: '/settings', icon: 'settings', labelKey: 'nav.settings', permission: SETTINGS_ROUTE_PERMISSIONS },
]
// Phone bottom bar shows this many primary destinations.
export const BOTTOM_BAR_PRIMARY_COUNT = 4
