import { useTranslation } from 'react-i18next'
import { Routes, Route, Navigate } from 'react-router-dom'
import { useAuth } from './context/AuthContext'
import LoadingScreen from './shared/components/LoadingScreen'
import Login from './pages/Login'
import ForgotPassword from './pages/ForgotPassword'
import ResetPassword from './pages/ResetPassword'
import Dashboard from './pages/Dashboard'
import Members from './pages/Members'
import Pastors from './pages/Pastors'
import PastorDetail from './pages/PastorDetail'
import Elders from './pages/Elders'
import Deacons from './pages/Deacons'
import PersonDetail from './pages/PersonDetail'
import Announcements from './pages/Announcements'
import CommunicantApprovals from './pages/CommunicantApprovals'
import Contributions from './pages/Contributions'
import Projects from './pages/Projects'
import Churches from './pages/Churches'
import ChurchDetail from './pages/ChurchDetail'
import Notifications from './pages/Notifications'
import Settings from './pages/Settings'
import Profile from './pages/Profile'
import FirstLogin, { FirstLoginRoute } from './pages/FirstLogin'
import Onboarding, { OnboardingRoute } from './pages/Onboarding'
import SearchResults from './pages/SearchResults'
import Layout from './components/Layout'
import TierGate from './components/TierGate'
import TierSessionBootstrapper from './components/TierSessionBootstrapper'
import LanguageSwitcher from './shared/components/LanguageSwitcher'
import SecurityGate from './components/SecurityGate'
import PermissionRoute from './shared/components/PermissionRoute'

const PORTAL_ROLES = ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN']

function cleanRole(value: unknown) {
  return String(value ?? '').toUpperCase().replace(/^ROLE_/, '').trim()
}

function titlesOf(user: unknown) {
  const record = user as { leadershipTitles?: unknown; titles?: unknown; leadershipTitle?: unknown }
  const found: unknown[] = []
  if (Array.isArray(record.leadershipTitles)) found.push(...record.leadershipTitles)
  if (Array.isArray(record.titles)) found.push(...record.titles)
  if (typeof record.leadershipTitle === 'string' && record.leadershipTitle.trim()) found.push(record.leadershipTitle)
  return found.map((title) => String(title).trim()).filter((title) => title.length > 0)
}

function portalAllows(user: unknown) {
  const record = user as { roles?: unknown } | null
  if (!record) return false
  const roles = Array.isArray(record.roles) ? record.roles.map(cleanRole) : []
  if (roles.some((role) => PORTAL_ROLES.includes(role))) return true
  return titlesOf(user).length > 0
}

function PortalDenied() {
  return (
    <div role="alert" className="page mx-auto max-w-xl px-4 py-16 text-center">
      <h1 className="text-2xl font-semibold tracking-tight text-ink">Access denied</h1>
      <p className="mt-2 text-sm text-ink-secondary">Your account has no portal access.</p>
      <p className="mt-1 text-sm text-ink-secondary">Contact your church administrator for help.</p>
    </div>
  )
}

function PublicRoute({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (user?.mustChangePassword) return <Navigate to="/first-login" replace />
  if (user?.securityState?.onboardingMissing?.includes('PROFILE')) return <Navigate to="/onboarding" replace />
  if (user) return <Navigate to="/dashboard" replace />
  return <>{children}</>
}

/**
 * Outer guard for portal routes. Denied members see
 * a denial panel with no portal data. Allowed users
 * keep all existing security and permission checks.
 */
function Protected({ permission, anyPermission, children }: {
  permission?: string | string[]
  anyPermission?: string[]
  children: React.ReactNode
}) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (user && !portalAllows(user)) return <PortalDenied />
  const content = <Layout>{children}</Layout>
  return (
    <SecurityGate>
      {permission || anyPermission
        ? <PermissionRoute permission={permission} anyPermission={anyPermission}>{content}</PermissionRoute>
        : content}
    </SecurityGate>
  )
}

function PortalRoutes() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/login" replace />} />
      <Route path="/login" element={<PublicRoute><Login /></PublicRoute>} />
      <Route path="/forgot-password" element={<PublicRoute><ForgotPassword /></PublicRoute>} />
      <Route path="/reset-password" element={<PublicRoute><ResetPassword /></PublicRoute>} />
      <Route path="/first-login" element={<FirstLoginRoute><FirstLogin /></FirstLoginRoute>} />
      <Route path="/onboarding" element={<OnboardingRoute><Onboarding /></OnboardingRoute>} />
      <Route path="/dashboard" element={<Protected><Dashboard /></Protected>} />
      <Route path="/search" element={<Protected><SearchResults /></Protected>} />
      <Route path="/members" element={<Protected anyPermission={['can_view_members', 'can_read_members', 'MEMBERS:VIEW', 'MEMBERS:READ']}><Members /></Protected>} />
      <Route path="/announcements" element={<Protected permission="can_read_announcements"><Announcements /></Protected>} />
      <Route path="/contributions" element={<Protected permission="can_read_contribution"><TierGate blockedTiers={['GUEST', 'NONE']}><Contributions /></TierGate></Protected>} />
      <Route path="/communicant-approvals" element={<Protected anyPermission={['can_update_members', 'MEMBERS:UPDATE', 'MEMBERS:VIEW']}><CommunicantApprovals /></Protected>} />
      <Route path="/churches" element={<Protected permission="can_read_church"><Churches /></Protected>} />
      <Route path="/churches/:id" element={<Protected permission="can_view_church"><ChurchDetail /></Protected>} />
      <Route path="/pastors" element={<Protected permission="can_read_pastor"><Pastors /></Protected>} />
      <Route path="/pastors/:id" element={<Protected permission="can_view_pastor"><PastorDetail /></Protected>} />
      <Route path="/elders" element={<Protected permission="can_read_elders"><Elders /></Protected>} />
      <Route path="/elders/:id" element={<Protected permission="can_view_elders"><PersonDetail /></Protected>} />
      <Route path="/deacons" element={<Protected permission="can_read_deacons"><Deacons /></Protected>} />
      <Route path="/deacons/:id" element={<Protected permission="can_view_deacons"><PersonDetail /></Protected>} />
      <Route path="/members/by-user/:userId" element={<Protected anyPermission={['can_view_members', 'MEMBERS:VIEW']}><PersonDetail /></Protected>} />
      <Route path="/members/:id" element={<Protected anyPermission={['can_view_members', 'MEMBERS:VIEW']}><PersonDetail /></Protected>} />
      <Route path="/projects" element={<Protected permission="can_read_projects"><Projects /></Protected>} />
      <Route path="/notifications" element={<Protected permission="can_read_notification"><Notifications /></Protected>} />
      <Route path="/settings" element={<Protected permission="can_read_settings"><Settings /></Protected>} />
      <Route path="/profile" element={<Protected><Profile /></Protected>} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>
  )
}

export default function App() {
  const { user } = useAuth()
  const ready = user ? portalAllows(user) : false
  return (
    <>
      {user && ready ? <TierSessionBootstrapper key={user.userId ?? user.username} /> : null}
      {!user ? <header><LanguageSwitcher /></header> : null}
      <PortalRoutes />
    </>
  )
}
