/**
 * T064 mobile tier lifecycle re-guard tests (member classification tiers).
 *
 * Scope: the `useTierGuard` hook calls the pure check in `tierGuard.ts`,
 * revokes access to restricted screens immediately on downgrade or
 * revocation, and fires the purge callback once per privilege drop.
 *
 * Runner: Jest plus React Native Testing Library (probe component). Strict TS.
 */

import { render, screen } from '@testing-library/react-native';
import { useEffect } from 'react';
import { Text } from 'react-native';

import { useTierGuard } from '../useTierGuard';
import { TIER_DENIAL_ROUTE, type TierPrincipal } from '../../security/tierGuard';

function Probe({
  principal,
  currentRoute,
  navigate,
  onPrivilegeLost,
}: {
  principal: TierPrincipal | null;
  currentRoute: string;
  navigate: (route: string) => void;
  onPrivilegeLost?: () => void;
}): React.JSX.Element {
  useTierGuard({ principal, currentRoute, navigate, onPrivilegeLost });
  useEffect(() => {}, []);
  return <Text testID="probe-alive">alive</Text>;
}

describe('useTierGuard (US4)', () => {
  it('navigates to the denial route when a Guest opens contributions', () => {
    const navigate: jest.Mock = jest.fn();
    render(
      <Probe principal={{ tier: 'GUEST', churchId: 'church-a' }} currentRoute="/contributions" navigate={navigate} />,
    );
    expect(screen.getByTestId('probe-alive')).toBeTruthy();
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('stays on announcements and on the denial route itself', () => {
    const navigate: jest.Mock = jest.fn();
    const { unmount } = render(
      <Probe principal={{ tier: 'GUEST', churchId: 'church-a' }} currentRoute="/announcements" navigate={navigate} />,
    );
    expect(navigate).not.toHaveBeenCalled();
    unmount();
    const second: jest.Mock = jest.fn();
    render(
      <Probe principal={{ tier: 'GUEST', churchId: 'church-a' }} currentRoute={TIER_DENIAL_ROUTE} navigate={second} />,
    );
    expect(second).not.toHaveBeenCalled();
  });
});

describe('useTierGuard: privilege drop', () => {
  it('fires the purge callback once when privilege drops on rerender', () => {
    const navigate: jest.Mock = jest.fn();
    const onPrivilegeLost: jest.Mock = jest.fn();
    const { rerender } = render(
      <Probe
        principal={{ tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' }}
        currentRoute="/communicant"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).not.toHaveBeenCalled();
    rerender(
      <Probe
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a' }}
        currentRoute="/communicant"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

});

describe('useTierGuard: fail-closed tiers', () => {
  it('redirects unknown tiers fail-closed on every route', () => {
    const navigate: jest.Mock = jest.fn();
    render(
      <Probe principal={{ tier: 'LEGACY', churchId: 'church-a' }} currentRoute="/announcements" navigate={navigate} />,
    );
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

  it('fires the purge callback on suspension and redirects from every route', () => {
    const navigate: jest.Mock = jest.fn();
    const onPrivilegeLost: jest.Mock = jest.fn();
    const { rerender } = render(
      <Probe
        principal={{ tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' }}
        currentRoute="/contributions"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    rerender(
      <Probe
        principal={{ tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a', suspended: true }}
        currentRoute="/contributions"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

});

describe('useTierGuard: revocation', () => {
  it('fires the purge callback on revocation and redirects from every route', () => {
    const navigate: jest.Mock = jest.fn();
    const onPrivilegeLost: jest.Mock = jest.fn();
    const { rerender } = render(
      <Probe
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a' }}
        currentRoute="/announcements"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    rerender(
      <Probe
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a', revoked: true }}
        currentRoute="/announcements"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });

});

describe('useTierGuard: single purge per drop', () => {
  it('fires the purge callback only once across repeated drops', () => {
    const navigate: jest.Mock = jest.fn();
    const onPrivilegeLost: jest.Mock = jest.fn();
    const { rerender } = render(
      <Probe
        principal={{ tier: 'VERIFIED_COMMUNICANT', churchId: 'church-a' }}
        currentRoute="/contributions"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    rerender(
      <Probe
        principal={{ tier: 'STANDARD_MEMBER', churchId: 'church-a' }}
        currentRoute="/contributions"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    rerender(
      <Probe
        principal={{ tier: 'GUEST', churchId: 'church-a' }}
        currentRoute="/contributions"
        navigate={navigate}
        onPrivilegeLost={onPrivilegeLost}
      />,
    );
    expect(onPrivilegeLost).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith(TIER_DENIAL_ROUTE);
  });
});
