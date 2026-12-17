/**
 * T081 residual — StatusScreen verified entry-link coverage.
 *
 * Scope: the two verified-badge link handlers (`handleOpenContributions`
 * and `handleOpenAnnouncements`) have zero hits. Pressing each link
 * closes the global function gap without touching status logic.
 *
 * Runner: Jest plus React Native Testing Library. Strict TS.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { VerificationStatusObject } from '../../api/types';
import { StatusScreen } from '../../features/status';

function verifiedStatus(): VerificationStatusObject {
  return {
    status: 'verified',
    effectiveTime: '2026-12-07T10:00:00.000Z',
    reasons: [],
    correctionSteps: [],
    churchId: 'church-019-a',
  };
}

describe('StatusScreen verified entry links (residual)', () => {
  it('opens contributions when the contributions link is pressed', () => {
    const onOpenContributions: jest.Mock = jest.fn();
    render(
      <StatusScreen status={verifiedStatus()} onOpenContributions={onOpenContributions} />,
    );
    expect(screen.getByTestId('verified-access')).toBeTruthy();
    fireEvent.press(screen.getByTestId('verified-contributions-link'));
    expect(onOpenContributions).toHaveBeenCalledTimes(1);
  });

  it('opens announcements when the announcements link is pressed', () => {
    const onOpenAnnouncements: jest.Mock = jest.fn();
    render(
      <StatusScreen status={verifiedStatus()} onOpenAnnouncements={onOpenAnnouncements} />,
    );
    fireEvent.press(screen.getByTestId('verified-announcements-link'));
    expect(onOpenAnnouncements).toHaveBeenCalledTimes(1);
  });
});
