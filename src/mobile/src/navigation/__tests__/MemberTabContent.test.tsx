/**
 * Member tab content wiring tests (028-platform-stabilization): the status
 * tab must receive the shell-owned gated client, so the profile container
 * never falls back to resolving its own stored-session transport. The
 * fallback bypasses the shell rotation gate, onSessionExpired wiring, and
 * injected origins.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { render, screen } from '@testing-library/react-native';

import type { ApiClient } from '../../api/client';
import type { VerificationStatusObject } from '../../api/types';
import type { MemberProfile } from '../../features/profile';
import type { TierPrincipal } from '../../security/tierGuard';
import { MemberTabContent } from '../MemberTabContent';
import { MEMBER_TABS } from '../memberTabs';

const MEMBER: TierPrincipal = { tier: 'STANDARD_MEMBER', churchId: 'church-a' };

const STATUS: VerificationStatusObject = {
  status: 'verified',
  effectiveTime: '2026-01-01T00:00:00Z',
  reasons: [],
  correctionSteps: [],
  churchId: '1',
};

const PROFILE: MemberProfile = {
  id: 7,
  firstName: 'Ada',
  lastName: 'Okafor',
  memberClass: 'ADULT',
  role: 'MEMBER',
  churchId: 3,
  status: 'ACTIVE',
  phone: '2348012345678',
  email: 'ada@example.com',
  address: '12 Broad Street',
  photoId: null,
};

type Request = Pick<ApiClient, 'request'>['request'];

function depsWith(client: Request) {
  return {
    client: { request: client },
    principal: MEMBER,
    status: STATUS,
    verified: true,
  };
}

describe('MemberTabContent transport wiring', () => {
  it('uses the injected shell client for the profile read', async () => {
    const request = jest.fn().mockResolvedValue(PROFILE) as unknown as Request;
    render(<MemberTabContent tab={MEMBER_TABS[0]} deps={depsWith(request)} />);

    expect(await screen.findByDisplayValue(PROFILE.phone)).toBeTruthy();
    expect(request).toHaveBeenCalledWith('/api/v1/members/me/profile', { method: 'GET' });
  });
});
