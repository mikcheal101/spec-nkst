// Route-to-screen mapping for the shell (028-platform-stabilization T009:
// extracted from App.tsx; T112: member destinations compose through the
// navigation tab content backed by the feature entry points, guest and
// legacy routes keep their screens).

import { View } from 'react-native';
import { AnnouncementsScreen } from '../features/announcements';
import { OnboardingScreen } from '../features/onboarding';
import { ForcedRotationScreen } from '../features/rotation';
import { SignInScreen } from '../features/sign-in';
import {
  canAccessRestricted,
  isRestrictedRoute,
  type VerificationGateStatus,
} from '../features/status';
import { MemberTabContent, type MemberTab } from '../navigation';
import { MEMBER_TABS } from '../navigation';
import { styles } from './styles';
import {
  isMemberRoute,
  ONBOARDING_ROUTE,
  ROTATION_ROUTE,
  SIGN_IN_ROUTE,
  STATUS_ROUTE,
  TIER_DENIAL_ROUTE,
} from './routes';
import { toStatusObject } from './sessionMappings';
import type { ShellState } from './useShellState';

/** Fail-closed render guard: a restricted route stays on status unless verified. */
export function effectiveRouteOf(
  route: string,
  verificationStatus: VerificationGateStatus,
  memberDenied = false,
): string {
  // H2: a leadership denial is sticky. Member navigation and the denial retry
  // only change the requested route; this guard keeps rendering the denial.
  if (memberDenied) return TIER_DENIAL_ROUTE;
  if (isRestrictedRoute(route) && !canAccessRestricted(verificationStatus)) return STATUS_ROUTE;
  return route;
}

/** Member tab matching the route; unknown member routes fall back to status. */
function tabOf(route: string): MemberTab {
  return MEMBER_TABS.find((tab) => tab.route === route) ?? MEMBER_TABS[0];
}

export function RouteContent({ shell }: { shell: ShellState }) {
  const route = effectiveRouteOf(shell.currentRoute, shell.verificationStatus, shell.memberDenied);
  if (route === ONBOARDING_ROUTE) return <OnboardingRoute shell={shell} />;
  if (route === ROTATION_ROUTE) {
    return <ForcedRotationScreen client={shell.apiClient} onSuccess={shell.handleAuthSuccess} />;
  }
  if (route === SIGN_IN_ROUTE) return <SignInRoute shell={shell} />;
  if (route === TIER_DENIAL_ROUTE) return <TierDenialRoute shell={shell} />;
  if (isMemberRoute(route)) {
    return (
      <MemberTabContent
        tab={tabOf(route)}
        deps={{
          client: shell.apiClient,
          principal: shell.resolvedTierPrincipal,
          status: toStatusObject(shell.verificationStatus),
          verified: canAccessRestricted(shell.verificationStatus),
          onSignIn: shell.handleSignIn,
          onResubmit: shell.handleResubmit,
          onStartOnboarding: shell.handleStartOnboarding,
        }}
      />
    );
  }
  return <StatusRoute shell={shell} />;
}

function TierDenialRoute({ shell }: { shell: ShellState }) {
  return (
    <AnnouncementsScreen
      announcements={[]}
      denied
      onRetry={shell.handleTierDenialRetry}
      onSwitchAccount={shell.handleSwitchAccount}
      switchAccountFailed={shell.switchAccountFailed}
    />
  );
}

function StatusRoute({ shell }: { shell: ShellState }) {
  return (
    <MemberTabContent
      tab={tabOf(STATUS_ROUTE)}
      deps={{
        client: shell.apiClient,
        principal: shell.resolvedTierPrincipal,
        status: toStatusObject(shell.verificationStatus),
        verified: canAccessRestricted(shell.verificationStatus),
        onSignIn: shell.handleSignIn,
        onResubmit: shell.handleResubmit,
        onStartOnboarding: shell.handleStartOnboarding,
      }}
    />
  );
}

function OnboardingRoute({ shell }: { shell: ShellState }) {
  return (
    <View testID="onboarding-route" style={styles.content}>
      <OnboardingScreen client={shell.apiClient} />
    </View>
  );
}

export function SignInRoute({ shell }: { shell: ShellState }) {
  return (
    <View testID="sign-in-route" style={styles.content}>
      <SignInScreen
        client={shell.signInClient}
        onSuccess={shell.handleAuthSuccess}
        onRotationRequired={() => shell.setCurrentRoute(ROTATION_ROUTE)}
      />
    </View>
  );
}
