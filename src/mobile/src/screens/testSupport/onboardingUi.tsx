// Shared render and query helpers for the OnboardingScreen suites
// (028-platform-stabilization T009: extracted so each test file stays under
// 300 lines). Not a test file: no describe/it lives here.

import { fireEvent, render, screen } from '@testing-library/react-native';
import { ApiClient, createGlobalFetcher } from '../../api/client';
import { OnboardingScreen } from '../../features/onboarding';
import {
  expectAccessibleTouchTarget as assertAccessibleTouchTarget,
  expectFitsViewport,
} from './layoutAssertions';

// T165: the screen requires the shell-owned client. Tests build it over the
// hand-rolled `fetch` stub (onboardingFixtures) with no session (rotation gate
// open), mirroring the old per-mount default transport.
function makeTestClient(): ApiClient {
  return new ApiClient({
    baseUrl: '',
    fetcher: createGlobalFetcher(),
    onRotationRequired: () => undefined,
  });
}

export function renderOnboarding(): void {
  render(<OnboardingScreen client={makeTestClient()} />);
}

export function pressButton(testID: string): void {
  fireEvent.press(screen.getByTestId(testID));
}

export function typeInto(label: string, value: string): void {
  fireEvent.changeText(screen.getByLabelText(label), value);
}

export function expectFitsNarrowViewport(): void {
  expectFitsViewport('onboarding-scroll', 'onboarding-form');
}

export function expectAccessibleTouchTarget(testID: string): void {
  assertAccessibleTouchTarget(testID);
}

export function fillCompleteForm(): void {
  typeInto('Display name', 'Adaeze Okafor');
  typeInto('Phone', '+2348012345678');
  typeInto('Email', 'adaeze.okafor@example.com');
  typeInto('Street', '12 Adeola Odeku Street');
  typeInto('City', 'Lagos');
  typeInto('State or region', 'Lagos State');
  typeInto('Country', 'Nigeria');
  // Nigeria uses postal codes (FR-102, T096): a complete form carries one.
  typeInto('Postal code', '100001');
  fireEvent.press(screen.getByText('Baptized'));
  typeInto('Baptism date', '2019-04-14');
  typeInto('Baptism place', 'Lagos Island Church');
  fireEvent.press(screen.getByText('Communicant'));
  typeInto('Communicant date', '2021-06-20');
  typeInto('Communicant place', 'Lagos Island Church');
}
