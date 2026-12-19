// Top-level shell views (028-platform-stabilization T009: extracted from
// App.tsx).

import { View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { StatusScreen } from '../features/status';
import { MemberNavigator } from '../navigation';
import { BottomTabBar, BrandHeader } from './ShellChrome';
import { effectiveRouteOf, RouteContent, SignInRoute } from './RouteContent';
import { isMemberRoute, SIGN_IN_ROUTE } from './routes';
import { toStatusObject } from './sessionMappings';
import { styles } from './styles';
import type { ShellState } from './useShellState';

export function MainShell({ shell }: { shell: ShellState }) {
  const route = effectiveRouteOf(shell.currentRoute, shell.verificationStatus, shell.memberDenied);
  if (isMemberRoute(route)) return <MemberShell shell={shell} route={route} />;
  return (
    <SafeAreaView style={styles.safeArea}>
      <BrandHeader />
      <View style={styles.content}>
        <RouteContent shell={shell} />
      </View>
      <BottomTabBar shell={shell} />
    </SafeAreaView>
  );
}

/**
 * T112 member experience: the three member destinations compose through
 * `MemberNavigator` with the route content in the tab slot. Guest and legacy
 * routes keep the legacy bar above.
 */
function MemberShell({ shell, route }: { shell: ShellState; route: string }) {
  return (
    <SafeAreaView style={styles.safeArea}>
      <BrandHeader />
      <MemberNavigator
        activeRoute={route}
        onNavigate={shell.setCurrentRoute}
        principal={shell.resolvedTierPrincipal}
        renderTab={() => <RouteContent shell={shell} />}
      />
    </SafeAreaView>
  );
}

/**
 * T105/T167 fail-closed expiry: while the session is expired the shell chrome
 * (header plus restricted nav) is replaced entirely - including on the
 * sign-in route - so no restricted content or nav can render. The sign-in
 * route still renders its form (fresh client, T163) so the T144 default
 * navigation stays observable; every other expired route renders
 * `StatusScreen sessionExpired`, which requires sign-in again.
 */
export function ExpiredShell({ shell }: { shell: ShellState }) {
  if (shell.currentRoute === SIGN_IN_ROUTE) return <SignInRoute shell={shell} />;
  return (
    <StatusScreen
      status={toStatusObject(shell.verificationStatus)}
      sessionExpired
      onSignIn={shell.handleSignIn}
    />
  );
}
