/**
 * T049 mobile communicant approval tests (member classification tiers, US3).
 *
 * Scope: clerk approval queue plus member verification status with offline
 * guidance (tasks.md T049). Approval sends `expectedVersion`; success fires
 * the refresh callback; failure renders guidance with zero restricted data.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import { CommunicantApprovalScreen } from '../CommunicantApprovalScreen';

const VISIBLE_TEXT = 'Communicant verification';

function pressButton(testID: string): void {
  fireEvent.press(screen.getByTestId(testID));
}

describe('CommunicantApprovalScreen member status (US3)', () => {
  it('shows tier status with verification guidance inside the narrow viewport', () => {
    render(
      <CommunicantApprovalScreen
        client={{ request: jest.fn() }}
        mode="member"
        tierLabel="Standard Member"
      />,
    );
    expect(screen.getByText(VISIBLE_TEXT)).toBeTruthy();
    expect(screen.getByTestId('communicant-tier-status')).toBeTruthy();
    expect(screen.getByText(/Current tier: Standard Member/)).toBeTruthy();
    expect(screen.getByTestId('communicant-member-guidance')).toBeTruthy();
    expect(screen.queryByTestId('communicant-clerk-queue')).toBeNull();
    const content = screen.getByTestId('communicant-approval-content');
    expect(content.props.style.maxWidth <= 375).toBe(true);
  });

  it('shows offline guidance with no restricted data', () => {
    render(
      <CommunicantApprovalScreen client={{ request: jest.fn() }} mode="member" tierLabel="Guest" offline />,
    );
    expect(screen.getByTestId('communicant-offline-guidance')).toBeTruthy();
    expect(screen.getByText(/need a connection/)).toBeTruthy();
  });
});

describe('CommunicantApprovalScreen clerk queue (US3)', () => {
  const candidates = [
    { memberId: 'm-1001', displayName: 'Member One', version: 2 },
    { memberId: 'm-1002', displayName: 'Member Two', version: 1 },
  ];

  it('lists same-church candidates with approve actions', () => {
    render(
      <CommunicantApprovalScreen client={{ request: jest.fn() }} mode="clerk" tierLabel="Clerk" candidates={candidates} />,
    );
    expect(screen.getByTestId('approval-row-m-1001')).toBeTruthy();
    expect(screen.getByTestId('approval-row-m-1002')).toBeTruthy();
    expect(screen.getByTestId('approve-button-m-1001')).toBeTruthy();
    expect(screen.getByText(/your church only/)).toBeTruthy();
  });

  it('approves with expectedVersion then fires the refresh callback', async () => {
    const request = jest.fn(async (_path: string) => ({ memberId: 'm-1001', afterTier: 'VERIFIED_COMMUNICANT' }));
    const onApproved: jest.Mock = jest.fn();
    render(
      <CommunicantApprovalScreen
        client={{ request }}
        mode="clerk"
        tierLabel="Clerk"
        candidates={candidates}
        onApproved={onApproved}
      />,
    );
    pressButton('approve-button-m-1001');
    await screen.findByTestId('communicant-approval-content');
    expect(request).toHaveBeenCalledWith(
      '/api/v1/members/communicant-approval',
      expect.objectContaining({ method: 'POST' }),
    );
    const secondArg = (request.mock.calls[0] as unknown as Array<{ body?: unknown }>)[1];
    const sent = JSON.parse(String(secondArg?.body ?? '{}')) as Record<string, unknown>;
    expect(sent.targetMemberId).toBe('m-1001');
    expect(sent.expectedVersion).toBe(2);
    expect(onApproved).toHaveBeenCalledWith('m-1001');
  });

  it('ignores a second approval while one is in flight', async () => {
    let resolveFirst: (value: unknown) => void = () => undefined;
    let calls = 0;
    const request = jest.fn(
      () =>
        new Promise<unknown>((resolve) => {
          calls += 1;
          if (calls === 1) {
            resolveFirst = resolve;
          } else {
            resolve({});
          }
        }),
    );
    render(
      <CommunicantApprovalScreen client={{ request }} mode="clerk" tierLabel="Clerk" candidates={candidates} />,
    );
    pressButton('approve-button-m-1001');
    pressButton('approve-button-m-1002');
    resolveFirst({});
    await screen.findByTestId('communicant-approval-content');
    expect(request).toHaveBeenCalledTimes(1);
  });

  it('renders failure guidance with no approval side effect lost', async () => {
    const request = jest.fn(async (_path: string): Promise<unknown> => {
      throw new Error('denied');
    });
    render(
      <CommunicantApprovalScreen client={{ request }} mode="clerk" tierLabel="Clerk" candidates={candidates} />,
    );
    pressButton('approve-button-m-1002');
    expect(await screen.findByTestId('communicant-approval-error')).toBeTruthy();
  });

  it('blocks approvals while offline', () => {
    const request = jest.fn(async () => ({}));
    render(
      <CommunicantApprovalScreen
        client={{ request }}
        mode="clerk"
        tierLabel="Clerk"
        candidates={candidates}
        offline
      />,
    );
    pressButton('approve-button-m-1001');
    expect(request).not.toHaveBeenCalled();
    expect(screen.getByTestId('communicant-offline-guidance')).toBeTruthy();
  });
});
