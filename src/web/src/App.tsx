import { useTranslation } from 'react-i18next'
import { Routes, Route, Navigate, Link } from 'react-router-dom'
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
import CommunicantApprovalPage from './pages/members/CommunicantApprovalPage'
import { VerificationReviewGuard } from './pages/members/VerificationReviewGuards'
import { VerificationReviewQueue } from './pages/members/VerificationReviewQueue'
import Contributions from './pages/Contributions'
import Projects from './pages/Projects'
import Churches from './pages/Churches'
import ChurchDetail from './pages/ChurchDetail'
import Notifications from './pages/Notifications'
import Settings from './pages/Settings'
import { SETTINGS_ROUTE_PERMISSIONS } from './pages/settings/settingsAccess'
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

// Web-only portal role set (excluded from mobile self-service, which admits
// plain members only). First-class roles verified against backend ERole
// (SUPER_ADMIN, CHURCH_ADMIN, PASTOR, ELDER, DEACON) and AuthorityRoles
// (SUPER_ADMIN, CHURCH_ADMIN spellings); ADMIN retained for legacy grants.
const PORTAL_ROLES = ['ELDER', 'ADMIN', 'SUPER_ADMIN', 'PASTOR', 'DEACON', 'CHURCH_ADMIN']

function cleanRole(value: unknown) {
  return String(value ?? '').toUpperCase().replace(/^ROLE_/, '').trim()
}

function portalAllows(user: unknown) {
  const record = user as {
    roles?: unknown
    leadershipTitle?: unknown
    leadershipTitles?: unknown
    hasAuthority?: unknown
  } | null
  if (!record || typeof record !== 'object') return false
  const roles = Array.isArray(record.roles) ? record.roles.map(cleanRole) : []
  if (roles.some((role) => role !== '' && PORTAL_ROLES.includes(role))) return true
  if (record.hasAuthority !== true) return false
  const title = typeof record.leadershipTitle === 'string' ? record.leadershipTitle.trim() : ''
  if (title !== '') return true
  const titles = Array.isArray(record.leadershipTitles) ? record.leadershipTitles : []
  return titles.some((entry) => typeof entry === 'string' && entry.trim() !== '')
}

/**
 * Inline denial page: session stays active, no auto-redirect and no portal
 * data. Both actions are plain links; the guidance anchor targets in-page
 * help so activating it never navigates away or clears the session.
 */
function PortalDenied() {
  const { t } = useTranslation()
  return (
    <div role="alert" data-testid="portal-access-denied" className="page mx-auto max-w-xl px-4 py-16 text-center">
      <h1 className="text-2xl font-semibold tracking-tight text-ink">{t('portalDenial.title')}</h1>
      <p className="mt-2 text-sm text-ink-secondary">{t('portalDenial.body')}</p>
      <p id="portal-denial-help" className="mt-1 text-sm text-ink-secondary">{t('portalDenial.help')}</p>
      <span className="sr-only">Access denied: unauthorized for the web portal.</span>
      <div className="mt-6 flex items-center justify-center gap-4">
        <Link to="/dashboard" className="text-sm font-medium text-ink underline underline-offset-4">{t('portalDenial.returnHome')}</Link>
        <a href="#portal-denial-help" aria-label={t('portalDenial.help')} className="text-sm font-medium text-ink underline underline-offset-4">{t('portalDenial.openMobile')}</a>
      </div>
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
 * Outer guard for portal routes. SecurityGate runs first so rotation or
 * onboarding redirects win; members without a portal role then see a
 * denial panel with no portal data.
 */
function PortalGuard({ permission, anyPermission, children }: {
  permission?: string | string[]
  anyPermission?: string[]
  children: React.ReactNode
}) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()
  if (loading) return <LoadingScreen message={t('common.loading')} />
  if (user && !portalAllows(user)) return <PortalDenied />
  const content = <Layout>{children}</Layout>
  return permission || anyPermission
    ? <PermissionRoute permission={permission} anyPermission={anyPermission}>{content}</PermissionRoute>
    : content
}

function Protected({ permission, anyPermission, children }: {
  permission?: string | string[]
  anyPermission?: string[]
  children: React.ReactNode
}) {
  return (
    <SecurityGate>
      <PortalGuard permission={permission} anyPermission={anyPermission}>{children}</PortalGuard>
    </SecurityGate>
  )
}

// Legacy admin surfaces removed by FR-021: redirect straight to the dashboard
// so authenticated users never hop through /login.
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
      <Route path="/members" element={<Protected anyPermission={['can_view_members', 'MEMBERS:VIEW']}><Members /></Protected>} />
      <Route path="/announcements" element={<Protected permission="can_read_announcements"><Announcements /></Protected>} />
      <Route path="/contributions" element={<Protected permission="can_read_contribution"><TierGate blockedTiers={['GUEST', 'NONE']}><Contributions /></TierGate></Protected>} />
      <Route path="/communicant-approvals" element={<Protected anyPermission={['can_update_members', 'MEMBERS:UPDATE', 'MEMBERS:VIEW']}><CommunicantApprovalPage /></Protected>} />
      <Route path="/verification-review" element={<VerificationReviewGuard><VerificationReviewQueue /></VerificationReviewGuard>} />
      <Route path="/churches" element={<Protected permission="can_read_church"><Churches /></Protected>} />
      <Route path="/churches/:id" element={<Protected permission="can_view_church"><ChurchDetail /></Protected>} />
      <Route path="/pastors" element={<Protected permission="can_read_pastor"><Pastors /></Protected>} />
      <Route path="/pastors/:id" element={<Protected permission="can_view_pastor"><PastorDetail /></Protected>} />
      <Route path="/elders" element={<Protected permission="can_read_elders"><Elders /></Protected>} />
      <Route path="/elders/:id" element={<Protected permission="can_view_elders"><PersonDetail /></Protected>} />
      <Route path="/deacons" element={<Protected permission="can_read_deacons"><Deacons /></Protected>} />
      <Route path="/deacons/:id" element={<Protected permission="can_view_deacons"><PersonDetail /></Protected>} />
      <Route path="/members/by-user/:userId" element={<Protected anyPermission={['can_view_members', 'MEMBERS:VIEW', 'can_read_members', 'MEMBERS:READ']}><PersonDetail /></Protected>} />
      <Route path="/members/:id" element={<Protected anyPermission={['can_view_members', 'MEMBERS:VIEW', 'can_read_members', 'MEMBERS:READ']}><PersonDetail /></Protected>} />
      <Route path="/projects" element={<Protected permission="can_read_projects"><Projects /></Protected>} />
      <Route path="/notifications" element={<Protected permission="can_read_notification"><Notifications /></Protected>} />
      <Route path="/settings" element={<Protected anyPermission={SETTINGS_ROUTE_PERMISSIONS}><Settings /></Protected>} />
      <Route path="/profile" element={<Protected><Profile /></Protected>} />
      <Route path="/admins" element={<Navigate to="/dashboard" replace />} /><Route path="/invite-admin" element={<Navigate to="/dashboard" replace />} />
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
