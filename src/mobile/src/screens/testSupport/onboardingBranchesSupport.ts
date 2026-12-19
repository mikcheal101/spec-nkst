// Shared helpers for the OnboardingScreen branch-coverage suites
// (028-platform-stabilization T009: extracted so each test file stays under
// 300 lines and every function under 35). Not a test file: no describe/it
// lives here.

import { fireEvent, screen, waitFor } from '@testing-library/react-native';
import type { ApiClient } from '../../api/client';

export const DRAFT_PATH = '/api/v1/members/me/profile/draft';
export const SAVE_DRAFT_PATH = '/api/v1/members/me/profile/draft';
export const SUBMIT_PATH = '/api/v1/members/me/profile/submit';
export const PHOTO_PATH = '/api/v1/members/me/profile/photo';

export type RequestStub = Pick<ApiClient, 'request'>;

export function stubRequest(
  handler: (path: string, options?: { method?: string }) => Promise<unknown>,
): RequestStub {
  const request = jest.fn(<T,>(path: string, options?: { method?: string }): Promise<T> =>
    handler(path, options) as unknown as Promise<T>,
  );
  return { request } as RequestStub;
}

export function callsOf(
  stub: RequestStub,
): Array<[string, { method?: string; body?: unknown } | undefined]> {
  const request = (stub as unknown as { request: jest.Mock }).request;
  return request.mock.calls as Array<[string, { method?: string; body?: unknown } | undefined]>;
}

export function putCalls(
  stub: RequestStub,
): Array<[string, { method?: string; body?: unknown } | undefined]> {
  return callsOf(stub).filter(([path, options]) => path === SAVE_DRAFT_PATH && options?.method === 'PUT');
}

export function expiredEnvelope(path: string): Record<string, unknown> {
  return {
    status: 401,
    error: 'Unauthorized',
    code: 'UNAUTHENTICATED',
    message: 'Session is missing, invalid, or expired.',
    path,
    correlationId: 'corr-onboarding-branches',
  };
}

export function rotationEnvelope(path: string): Record<string, unknown> {
  return {
    status: 403,
    error: 'Forbidden',
    code: 'ROTATION_REQUIRED',
    message: 'Rotation is required.',
    path,
    correlationId: 'corr-onboarding-branches',
  };
}

export function fillText(label: string, value: string): void {
  fireEvent.changeText(screen.getByLabelText(label), value);
}

export function fillBasics(country: string, postal: string): void {
  fillText('Display name', 'Adaeze Okafor');
  fillText('Phone', '+2348012345678');
  fillText('Email', 'ada@example.com');
  fillText('Street', '12 Adeola Odeku Street');
  fillText('City', 'Lagos');
  fillText('State or region', 'Lagos State');
  fillText('Country', country);
  fillText('Postal code', postal);
}

export function chooseNotBaptizedNotCommunicant(): void {
  fireEvent.press(screen.getByText('Not baptized'));
  fireEvent.press(screen.getByText('Not communicant'));
}

export async function uploadPhotoThroughStub(): Promise<void> {
  fireEvent.press(screen.getByTestId('photo-pick-button'));
  fireEvent.press(screen.getByRole('checkbox', { name: /photo consent/i }));
  fireEvent.press(screen.getByTestId('photo-upload-button'));
  await waitFor(() => {
    expect(screen.getByTestId('photo-preview')).toBeTruthy();
  });
}

export function fullDraft(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    displayName: 'Adaeze Okafor',
    phone: '+2348012345678',
    email: 'ada@example.com',
    street: '12 Adeola Odeku Street',
    city: 'Lagos',
    state: 'Lagos State',
    country: 'Nigeria',
    postalCode: '100001',
    baptismStatus: 'baptized',
    baptismDate: '2020-04-12',
    baptismPlace: 'Lagos',
    communicantStatus: 'communicant',
    communicantDate: '2021-05-30',
    communicantPlace: 'Lagos',
    photoId: 'photo-1',
    previewUrl: 'https://media.test/photo-1',
    ...overrides,
  };
}
