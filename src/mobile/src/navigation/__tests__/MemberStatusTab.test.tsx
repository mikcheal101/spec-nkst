/**
 * T133 member status tab: the live profile editor hydrates from the gated
 * transport, saves with feedback, renders field errors, and keeps the
 * verification branches and existing testIDs.
 *
 * Red proof: the tab mounts the placeholder profile with inert handlers
 * until T133 lands (no profile read, no feedback, no field errors).
 *
 * Runner: Jest plus React Native Testing Library. Strict TS: no `any`.
 */

import { fireEvent, render, screen } from '@testing-library/react-native';

import type { VerificationStatusObject } from '../../api/types';
import type { MemberProfile, ProfileRequest } from '../../features/profile';
import { MemberStatusTab } from '../MemberStatusTab';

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

type RequestHandler = (
  path: string,
  options?: { method?: string; body?: string | FormData },
) => Promise<unknown>;

function clientOf(handler: RequestHandler): ProfileRequest {
  return { request: jest.fn(handler) as unknown as ProfileRequest['request'] };
}

function profileClient(): ProfileRequest {
  return clientOf(() => Promise.resolve(PROFILE));
}

beforeEach(() => {
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

afterEach(() => {
  delete process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS;
});

describe('MemberStatusTab: verification gate', () => {
  it('keeps the verification branches and the profile editor for a verified member', async () => {
    render(<MemberStatusTab status={STATUS} verified client={profileClient()} />);
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
    expect(screen.getByTestId('verified-access')).toBeTruthy();
    expect(screen.getByTestId('status-region')).toHaveStyle({ maxHeight: 240 });
    expect(await screen.findByDisplayValue(PROFILE.phone)).toBeTruthy();
  });

  it('keeps the profile editor hidden until verified', () => {
    render(<MemberStatusTab status={STATUS} verified={false} />);
    expect(screen.getByTestId('status-scroll')).toBeTruthy();
    expect(screen.getByTestId('status-region')).toHaveStyle({ flex: 1 });
    expect(screen.queryByTestId('profile-phone-input')).toBeNull();
  });

  it('keeps the editor mounted without a resolved session', () => {
    render(<MemberStatusTab status={STATUS} verified />);
    expect(screen.getByTestId('profile-phone-input')).toBeTruthy();
    expect(screen.getByTestId('profile-save')).toBeTruthy();
  });
});

describe('MemberStatusTab: profile hydration and save', () => {
  it('hydrates the form fields from the gated transport', async () => {
    render(<MemberStatusTab status={STATUS} verified client={profileClient()} />);
    expect(await screen.findByDisplayValue('ada@example.com')).toBeTruthy();
    expect(screen.getByTestId('profile-address-input').props.value).toBe('12 Broad Street');
  });

  it('renders the phone field error when save rejects an invalid draft', async () => {
    render(<MemberStatusTab status={STATUS} verified client={profileClient()} />);
    await screen.findByDisplayValue(PROFILE.phone);
    fireEvent.changeText(screen.getByTestId('profile-phone-input'), '');
    fireEvent.press(screen.getByTestId('profile-save'));
    expect(screen.getByTestId('profile-phone-error')).toBeTruthy();
  });

  it('saves through the adapter and renders the success feedback title', async () => {
    const updated: MemberProfile = { ...PROFILE, phone: '2348099999999' };
    const client = clientOf((_path, options) =>
      options?.method === 'PATCH' ? Promise.resolve(updated) : Promise.resolve(PROFILE),
    );
    render(<MemberStatusTab status={STATUS} verified client={client} />);
    await screen.findByDisplayValue(PROFILE.phone);
    fireEvent.changeText(screen.getByTestId('profile-phone-input'), '2348099999999');
    fireEvent.press(screen.getByTestId('profile-save'));
    const title = await screen.findByTestId('profile-feedback-title');
    expect(title).toHaveTextContent('Profile saved');
  });
});

describe('MemberStatusTab: E2E photo stub', () => {
  it('sets the photo preview through the E2E picker stub', async () => {
    process.env.EXPO_PUBLIC_E2E_VERIFICATION_STATUS = 'verified';
    render(<MemberStatusTab status={STATUS} verified client={profileClient()} />);
    fireEvent.press(await screen.findByTestId('profile-photo-pick'));
    expect(await screen.findByTestId('profile-photo-preview')).toBeTruthy();
  });
});
